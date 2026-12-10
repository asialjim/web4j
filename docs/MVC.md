# MVC 层（`web4j-spring-mvc`）

响应包装、异常映射、过滤链——纯 Spring MVC，不涉及安全框架。

---

## 响应包装：`ResponseAdvice`

所有 `@RestController` 的返回值自动包成 `standard4j` 的 `Result<T>`。

```java
@GetMapping("/users/{id}")
public User get(@PathVariable Long id) { return userService.find(id); }
```

响应：

```json
{ "success": true, "status": 200, "code": "0", "message": "OK", "data": { "id": 1 } }
```

### 判定集中在 `supports`

`ResponseBodyAdvice` 的两个方法分工：

```java
public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType)
public Object beforeBodyWrite(Object body, ...)
```

`web4j` 把**所有跳过判定**放在 `supports`，`beforeBodyWrite` 只做包装或原样放行。

这样做的理由：`beforeBodyWrite` 的返回值会**替换**原响应体——如果它返回 `null` 想表示"不处理"，实际会把响应体清空。所以"不处理"必须在 `supports` 阶段就决定，让 Spring 根本不调用 `beforeBodyWrite`。

### 四种跳过情形

| 情形 | 判定位置 | 说明 |
|---|---|---|
| 方法标了 `@IgnoreWrapResult` | `supports` | 显式声明不包 |
| 返回类型是 `Result` 及其子类 | `supports` | 已经包过了 |
| `body` 已经是 `Result` 实例 | `beforeBodyWrite` | 运行时兜底（如异常处理器的返回） |
| Content-Type 不适配 | `beforeBodyWrite` | 文件下载、SSE 流、`text/plain` 等 |

第三种是必要兜底：`@ExceptionHandler` 的返回值类型声明可能是 `ResponseEntity<?>`，`supports` 看到的 `parameterType` 不是 `Result`，但实际 `body` 是 `Result`。

### `@IgnoreWrapResult`

```java
@IgnoreWrapResult
@GetMapping("/health")
public String health() { return "ok"; }
```

标在方法上，只影响这一个方法。

```java
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface IgnoreWrapResult { }
```

标在类上则整个 Controller 都不包装。

### 为什么不默认关闭

"忘一次就出错"的概率远高于"多包了一次"的代价：

- 忘了包 → 前端解析失败，但很显眼，测试能发现
- 多包了一次 → 前端每个接口都要 `res.data.data`，也要改

两者都难受，但**默认关闭**意味着新加的接口如果不小心，就会以裸格式暴露出去，且可能长期没人发现。默认开启 + 显式跳过，代码能自解释。

---

## 异常映射：`ExceptionAdvice`

```java
@ExceptionHandler(Throwable.class)
public ResponseEntity<?> handle(Throwable throwable, HttpServletRequest request)
```

**一个处理器兜住所有异常**，具体分派交给 `ThrowMapper`。

### 为什么不是多个 `@ExceptionHandler`

```java
// 不这么做
@ExceptionHandler(BusinessException.class) ...
@ExceptionHandler(SystemException.class) ...
@ExceptionHandler(IllegalArgumentException.class) ...
```

问题：新增异常类型时要改这个类。而且 Spring 的 `@ExceptionHandler` 解析顺序、父子类匹配容易踩坑（`BusinessException extends RuntimeException`，两个都标了谁生效？）。

用 `ThrowMapper` 分派：

```java
public interface ThrowMapper<T extends Throwable> {
    int order();
    Class<T> throwClass();
    ExceptionMapping<?> map(T throwable, HttpServletRequest request);
}
```

- `order()` 决定优先级
- `throwClass()` 声明处理哪种类型
- 按类型精确匹配，不依赖继承链的顺序

### 内置映射器

| 映射器 | 处理 | 结果 |
|---|---|---|
| `VirtualMachineErrorMapper` | `OutOfMemoryError`、`StackOverflowError` | 503「服务暂时不可用」 |
| `BusinessExceptionMapper` | `standard4j` 的 `BusinessException` | 按自身 `ResCode` |
| `SystemExceptionMapper` | `standard4j` 的 `SystemException` | 按自身 `ResCode` |
| `IOExceptionMapper` | `IOException` | 500 |
| `RuntimeExceptionMapper` | 其它 `RuntimeException` | 500 |
| `ExceptionMapper` | 受检异常 | 500 |
| `ErrorMapper` | 其它 `Error` | 500 |
| `ThrowableMapper` | 兜底 | 500 |

### `VirtualMachineError` 为什么单独处理

```java
public class VirtualMachineErrorMapper implements ThrowableMapper<VirtualMachineError> {
    private static final SimpleResCode VM_EXHAUSTED =
            SimpleResCode.of("STD.SYSTEM.VM.EXHAUSTED", "服务暂时不可用", 503);
}
```

`OutOfMemoryError`、`StackOverflowError` 表示 JVM 已经不健康：

- **不能**包装成普通 500 继续跑——可能还会继续 OOM
- 返回 **503** 而不是 500——语义是"服务暂时不可用"，负载均衡应该把它摘掉
- 消息不暴露细节——`java.lang.OutOfMemoryError: Java heap space` 不能给前端看

### 状态码：两条线

`BusinessException` 的 HTTP 状态取自它自己的 `ResCode.getStatus()`——**不是固定值**：

```java
public <R> ExceptionMapping<R> doMapping(BusinessException ex) {
    ResCode resCode = ex.resCode();
    return new ExceptionMapping<>(resCode.getStatus(), Result.fail(resCode, ex.getMessage()));
}
```

所以：

```java
public enum OrderErrorCode implements ResCode {
    ORDER_NOT_FOUND("B0101", "订单不存在", 404),      // → HTTP 404
    ORDER_PAID     ("B0102", "订单已支付", 409),      // → HTTP 409
    STOCK_SHORTAGE ("B0103", "库存不足", 422);        // → HTTP 422
}
```

**为什么不用固定 400**：`400 Bad Request` 的语义是"请求读不懂"（参数缺失、JSON 格式错）。而业务异常通常是"请求读懂了，但业务规则不允许"——余额不足、状态不匹配、库存不够。这类用 `422 Unprocessable Entity` 更准确。

**为什么不统一用 200**：那会让所有业务失败在监控上和成功长得一样，5xx 率、错误率全部失真。

结论：**状态码和业务码是两条线，都要有**

```text
HTTP 状态码  →  网关 / 监控 / 告警 关心
Result.code  →  业务代码关心细分的错误原因
```

只给状态码，前端拿不到"余额不足"和"库存不足"的区别；只给 code，网关和监控看不出有没有出错。

### 不泄露内部信息

兜底映射返回的 `Result` 里：

```json
{ "success": false, "status": 500, "code": "STD.SYSTEM.UNKNOWN", "message": "系统繁忙，请稍后重试", "data": null }
```

**堆栈只进日志，不进响应。**

### 自定义映射

实现 `ThrowMapper` 并注册为 Bean：

```java
@Component
public class ValidationExceptionMapper implements ThrowMapper<MethodArgumentNotValidException> {

    @Override public int order() { return 100; }
    @Override public Class<MethodArgumentNotValidException> throwClass() {
        return MethodArgumentNotValidException.class;
    }
    @Override public ExceptionMapping<?> map(MethodArgumentNotValidException ex, HttpServletRequest req) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
            .map(e -> e.getField() + ": " + e.getDefaultMessage())
            .collect(Collectors.joining("; "));
        return new ExceptionMapping<>(400, Result.fail(400, "V0001", msg));
    }
}
```

`order()` 越小优先级越高。内置映射器用的是 `BUILT_IN_ORDER` 常量，自定义的用更大的值就不会覆盖内置行为。

### 覆盖 `ExceptionAdvice`

```java
@RestControllerAdvice
public class MyExceptionAdvice extends ExceptionAdvice {
    // 复用父类的 @ExceptionHandler(Throwable.class)
    // 或者重写 handle 方法
}
```

库不预设包名——`ExceptionAdvice` 是普通类，标不标 `@RestControllerAdvice` 由使用方决定。

---

## 过滤链

### `LogFilter`

记录每个请求的方法、路径、耗时、状态。

```text
[web]-请求-开始 method=GET path=/api/users/{id}
[web]-请求-结束 status=200 cost=12ms
```

日志格式遵循 `[主题]-操作-详情` 约定，只用 `debug` / `warn` / `error`。

### `Web4jAuthFilter`

从请求里取凭证（令牌），但**不验证**——只负责提取和放入上下文。验证由安全框架适配层做。

```java
public class Web4jCredentialExtractor {
    // 从 header 或 cookie 取 token / csrf
    // 支持配置 header 名（token-key / csrf-key）
}
```

### `FilterFailureDispatcher`

Filter 里抛异常时，`@RestControllerAdvice` 捕获不到（Filter 在 DispatcherServlet 之前）。

`FilterFailureDispatcher` 的处理方式：

```text
Filter 抛异常
    │
    ▼  写入 request attribute（FilterFailureAttributes）
    ▼  转发到 FilterFailureController
    ▼  Controller 抛出来，走 ExceptionAdvice
    ▼  返回统一的 Result 结构
```

这样 Filter 阶段的失败和 Controller 阶段的失败，前端看到的格式一致。

`FilterFailureController` 是个内部 Controller，路径由 `RequestPaths` 定义。

---

## `PageQuery`

```java
public record PageQuery(int page, int size) {
    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 500;

    public static PageQuery of(Integer page, Integer size);
    public PageMeta toMeta(long totalRecords);
    public int offset();
}
```

用法：

```java
@GetMapping("/users")
public Result<List<User>> list(
        @RequestParam(required = false) Integer page,
        @RequestParam(required = false) Integer size) {

    PageQuery pq = PageQuery.of(page, size);        // null 自动用默认值
    List<User> users = userService.find(pq.offset(), pq.size());
    long total = userService.count();

    return Result.ok(users);                         // 或自己组合 PageMeta
}
```

### 边界保护

| 参数 | 处理 |
|---|---|
| `page == null` | 用 `DEFAULT_PAGE = 1` |
| `size == null` | 用 `DEFAULT_SIZE = 20` |
| `page < 1` | 归一到 1 |
| `size > MAX_SIZE` | 截断到 500 |
| `size < 1` | 归一到 1 |

`MAX_SIZE = 500` 防止有人传 `size=999999` 拖垮数据库。

### 与 `PageMeta` 的配合

`standard4j` 的 `PageMeta` 是 `(currentPage, pageSize, totalPages, totalRecords)`：

```java
PageMeta meta = pq.toMeta(totalRecords);
```

`toMeta` 自动算 `totalPages`。

**`PageQuery` 只处理请求侧，`PageMeta` 只处理响应侧**，两者不混在一起。

---

## 配置

```yaml
web4j:
  security:
    session:
      secret: <至少 16 字节>
      max-age-seconds: 1800
      token-key: x-web4j-token
      csrf-key: x-web4j-csrf
      source: HEADER                    # HEADER | COOKIE
      permit-all:
        - /public/**
        - /actuator/health
    internal:
      secret: <内部调用密钥>
      max-age-seconds: 30
```

`permit-all` 里的路径走 `RequestPaths` 匹配，支持 Ant 风格通配。

---

## 相关文档

- [ARCHITECTURE.md](ARCHITECTURE.md) — 总体架构
- [SESSION.md](SESSION.md) — 会话令牌
- [SECURITY.md](SECURITY.md) / [SHIRO.md](SHIRO.md) — 安全框架集成
- [standard4j 的 EXCEPTION.md](../../standard4j/docs/EXCEPTION.md) — `ResCode` 与 `Result`
