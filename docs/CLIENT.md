# 声明式客户端与内部调用（`web4j-spring-client`）

把"调另一个服务"从手写 URL 拼接变成接口调用，同时处理内部调用签名。

---

## 声明式客户端

```java
@MicroServiceClient("order-service")
public interface OrderClient {

    @GetExchange("/orders/{id}")
    Result<Order> findById(@PathVariable Long id);

    @PostExchange("/orders")
    Result<Long> create(@RequestBody CreateOrderCmd cmd);
}
```

```java
@EnableWeb4jClients
@SpringBootApplication
public class App { }
```

调用：

```java
@Autowired OrderClient orderClient;

Result<Order> r = orderClient.findById(10086L);
```

`OrderClient` 没有实现类——`Web4jClientRegistrar` 在运行期生成代理。

---

## `@MicroServiceClient`

```java
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface MicroServiceClient {
    @AliasFor("value")
    String service() default "";

    @AliasFor("service")
    String value() default "";
}
```

`service` 是**服务名**，不是 URL。实际地址从配置读：

```yaml
web4j:
  client:
    services:
      order-service: http://order.internal:8080
      user-service: http://user.internal:8080
```

### 为什么用服务名而不是 URL

```java
// 不这么做
@MicroServiceClient("http://order.internal:8080")
```

URL 会变：

- 开发 / 测试 / 生产环境不同
- 服务迁移、扩容、加负载均衡
- Kubernetes 里是 `http://order-service.namespace.svc.cluster.local`

服务名是**逻辑标识**，地址是**部署细节**。注解里写地址意味着改环境要改代码。

---

## `@EnableWeb4jClients`

```java
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(Web4jClientRegistrar.class)
public @interface EnableWeb4jClients {
    String[] basePackages() default {};
}
```

扫描 `@MicroServiceClient` 接口并生成代理。`basePackages` 不填则用启动类所在包。

---

## 适配层：`HttpExchangeAdapterFactory`

```java
public interface HttpExchangeAdapterFactory {
    HttpExchangeAdapter build(@Nullable MicroServiceClient client,
                              @Nullable HttpExchange exchange);
}
```

Spring 6.1 引入了 `@HttpExchange` 抽象（`@GetExchange`、`@PostExchange` 等），具体实现由 `RestClient` 或 `WebClient` 提供。

`web4j` 把两者的差异封在 `HttpExchangeAdapterFactory` 后面：

| 模块 | 适配 |
|---|---|
| `web4j-spring-client-restclient` | `RestClientHttpExchangeAdapterFactory` |
| `web4j-spring-client-webclient` | `WebClientHttpExchangeAdapterFactory` |

### 选哪个

| | `RestClient` | `WebClient` |
|---|---|---|
| 模型 | 同步阻塞 | 异步非阻塞（`Mono` / `Flux`） |
| 依赖 | Spring Web MVC | Spring WebFlux（引入 Reactor） |
| 适用 | 传统 MVC 应用 | 响应式应用、高并发 IO |

**同一个应用只能引一个**——两个都引会导致 Bean 冲突（`HttpExchangeAdapterFactory` 有两个实现）。

---

## 内部调用签名

### 问题

服务 A 调服务 B，怎么证明"这是 A 发来的，不是外部伪造的"？

选型考虑：

| 方案 | 问题 |
|---|---|
| 传用户 token | 内部接口可能没有用户上下文（定时任务、消息消费） |
| IP 白名单 | 容器环境 IP 不稳定 |
| 网络隔离 | 假设能做到就不需要应用层防护，但很多环境做不到 |
| **HMAC 签名** | 不依赖网络和用户上下文，纯应用层 |

### 签名内容

```text
signature = HMAC-SHA256(secret, method + path + timestamp + body)
```

覆盖四个部分：

- `method` — 防止把 GET 改成 POST 重放
- `path` — 防止把请求转发到别的接口
- `timestamp` — 防止重放（配合时间窗）
- `body` — 防止篡改请求内容

### 请求头

```java
public interface InternalCallHeaders {
    String KEY       = "x-internal-key";      // 调用方标识（服务名）
    String SIGNATURE = "x-internal-sig";      // 签名
    String RES_STATUS = "x-res-status";       // 响应：HTTP 状态
    String RES_CODE   = "x-res-code";         // 响应：业务码
    String RES_MSG    = "x-res-msg";          // 响应：消息
    String RES_TOTAL  = "x-res-total";        // 响应：总数（分页）
}
```

### 发送侧：`InternalCallSigner`

自动给内部调用加签名头。配置：

```yaml
web4j:
  client:
    service: order-service              # 本服务名，写进 x-internal-key
    internal-call-enabled: true
    max-age-seconds: 30
  security:
    internal:
      secret: <签名密钥>
```

`max-age-seconds` 默认 **30 秒**——内部调用是机器对机器，不需要人工操作的时间窗，短时效就够了。

### 接收侧：`HmacInternalCallDetector`

```java
public class HmacInternalCallDetector implements InternalCallDetector {
    // ① 请求头里没有 x-internal-sig → 不是内部调用
    // ② 验签 + 检查时间窗
    // ③ 通过 → 标记为内部调用
}
```

验证通过后，`InternalCallContext` 里能拿到调用方服务名：

```java
if (InternalCallContext.isInternal()) {
    String caller = InternalCallContext.callerService();
    // 内部接口逻辑
}
```

### 为什么叫 "Detector" 而不是 "Verifier"

"检测"包含两层判断：

1. 这个请求**是不是**内部调用（有没有签名头）
2. 如果是，签名**对不对**

不是内部调用时，`Detector` 返回"否"，请求继续走普通路径（可能被用户认证拦截）。签名错误时抛异常——那是明确的攻击或配置错误。

---

## 响应头解包

内部调用的响应除了 body，还在头里带了元数据：

```text
x-res-status: 200
x-res-code: 0
x-res-msg: OK
x-res-total: 1523
```

`InternalResultDecoder` 负责解析：

```java
public class InternalResultDecoder {
    // 把响应头 + body 还原成 Result<T>
}
```

### 为什么元数据也放头里

`Result<T>` 已经包含这些字段了。放头里的场景是：

**流式响应 / 文件传输**——body 不是 JSON，没法带 `Result` 结构。这时元数据只能在头里。

---

## 完整示例

```java
// 定义客户端
@MicroServiceClient("order-service")
public interface OrderClient {

    @GetExchange("/orders/{id}")
    Result<Order> findById(@PathVariable Long id);

    @GetExchange("/orders")
    Result<List<Order>> list(@RequestParam Long userId,
                             @RequestParam int page,
                             @RequestParam int size);
}

// 启用
@EnableWeb4jClients
@SpringBootApplication
public class ConsumerApp { }

// 配置
// web4j:
//   client:
//     service: user-service
//     services:
//       order-service: http://order.internal:8080
//   security:
//     internal:
//       secret: <32 字节>

// 使用
@Service
public class UserOrderService {
    private final OrderClient orderClient;

    public List<Order> ordersOf(Long userId) {
        Result<List<Order>> r = orderClient.list(userId, 1, 20);
        return r.success() ? r.data() : List.of();
    }
}
```

服务端（order-service）：

```java
@GetMapping("/orders/{id}")
public Result<Order> get(@PathVariable Long id) {
    // 如果这是内部接口，可以要求必须内部调用
    if (!InternalCallContext.isInternal())
        throw new BusinessException(SimpleResCode.of("E403", "仅限内部调用", 403));

    return Result.ok(orderService.find(id));
}
```

---

## 相关文档

- [ARCHITECTURE.md](ARCHITECTURE.md) — 内部调用在架构中的位置
- [MVC.md](MVC.md) — `HmacInternalCallDetector` 在 MVC 过滤链里
- [util4j 的 CRYPTO.md](../../util4j/docs/CRYPTO.md) — HMAC 常量时间比较
- [standard4j 的 EXCEPTION.md](../../standard4j/docs/EXCEPTION.md) — `Result` 结构
