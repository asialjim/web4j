# web4j 设计决策

---

## D1：为什么响应包装默认开启

**替代方案**：默认不包，需要包的接口显式声明。

**否掉的原因**：漏包的后果比多包的后果严重。

| | 漏包 | 多包 |
|---|---|---|
| 表现 | 前端拿到裸对象，解析成 `undefined` | 前端多一层 `.data` |
| 发现时机 | 可能到联调才发现，甚至上线后 | 立刻能看出不对 |
| 修复成本 | 每个遗漏的接口都要改 | 加一个注解 |

默认开启 + 显式跳过，让"这个接口不包装"成为代码里可见的声明。

---

## D2：为什么有四种跳过包装的方式

看起来冗余，但每种对应一个真实场景：

| 方式 | 场景 |
|---|---|
| `@IgnoreWrapResult` | 单个接口需要裸返回（第三方回调、健康检查） |
| 返回类型是 `Result` | 已经手动构造了完整响应（含自定义 status） |
| `body` 已是 `Result`（运行时） | `@ExceptionHandler` 的返回值声明类型是 `ResponseEntity<?>` |
| Content-Type 不适配 | 文件下载、SSE、`text/plain` |

第三种是**必要兜底**：`supports` 看到的 `parameterType` 是声明的返回类型，但实际 `body` 可能是别的。

第四种是因为包装成 JSON 会破坏二进制流和事件流。

---

## D3：为什么所有判定放在 `supports`

`ResponseBodyAdvice` 有两个方法，但只有 `supports` 能真正"跳过"：

```java
public interface ResponseBodyAdvice<T> {
    boolean supports(MethodParameter returnType, Class converterType);
    T beforeBodyWrite(T body, MethodParameter returnType, ...);
}
```

`supports` 返回 `false` → Spring 根本不会调用 `beforeBodyWrite`。

`beforeBodyWrite` 返回 `null` → **会把响应体清空**，不是"不处理"。

所以：

```java
// 正确：判定在 supports，beforeBodyWrite 只做包装
public boolean supports(...) { return !skip(...); }
public Object beforeBodyWrite(Object body, ...) {
    if (body instanceof Result) return body;    // 运行时兜底
    return Result.ok(body);
}
```

如果反过来把判定写在 `beforeBodyWrite` 里返回 `null`，响应体就没了。

---

## D4：为什么用一个 `@ExceptionHandler(Throwable.class)`

**替代方案**：为每种异常写一个 `@ExceptionHandler`。

**否掉的原因**：

1. **新增异常类型要改这个类**——不符合开闭原则
2. **父子类匹配顺序易错**——`BusinessException extends RuntimeException`，两个都标了哪个生效？Spring 的解析规则是"最具体的匹配"，但依赖这个行为很脆弱
3. **无法在库内扩展**——使用方想加一种异常处理，只能改库的代码或覆盖整个 Advice

用 `ThrowMapper` SPI 分派：

```java
public interface ThrowMapper<T extends Throwable> {
    int order();
    Class<T> throwClass();
    ExceptionMapping<?> map(T throwable, HttpServletRequest request);
}
```

使用方注册 Bean 就能加新类型，`order()` 控制优先级。

---

## D5：为什么 `VirtualMachineError` 返回 503 而不是 500

```java
private static final SimpleResCode VM_EXHAUSTED =
        SimpleResCode.of("STD.SYSTEM.VM.EXHAUSTED", "服务暂时不可用", 503);
```

三个理由：

1. **语义准确** — `OutOfMemoryError` 意味着"这个实例暂时不可用"，不是"处理逻辑出错"
2. **负载均衡会摘掉** — 502/503 通常触发健康检查失败，500 不会
3. **消息不暴露细节** — `java.lang.OutOfMemoryError: Java heap space` 不能给前端

**不吞异常**：`VirtualMachineError` 仍然向上传播到日志，只是响应体包装成 503。

---

## D6：为什么 `SessionStore` 只给契约

会话存哪是**部署决策**：

| 存储 | 场景 | 代价 |
|---|---|---|
| Redis | 多实例、高性能 | 引入 Redis |
| 数据库 | 审计要求 | 性能低 |
| 内存 Map | 单机开发 | 重启丢失 |
| 两级 | 高频读 | 实现复杂 |

如果库自带 Redis 实现，不用 Redis 的项目要么被迫引 Redis，要么自己重写一遍。

而且不同项目对 `SessionStore` 的语义要求不同：

- 有的要"会话永不过期"（配合手动踢出）
- 有的要"闲置 30 分钟过期"
- 有的要"最多 3 个设备在线"

这些都影响 `put` 的实现（是否先删旧会话、是否限制数量）。库无法预设。

---

## D7：为什么令牌是自包含的

```text
token = Base64(sessionId) . Base64(timestamp) . Base64(MAC)
```

**替代方案**：随机字符串 + 服务端存"token → sessionId"映射。

**否掉的原因**：

1. **多一次存储** — 映射表要存、要查、要清
2. **映射表本身要有 TTL** — 与 session 的 TTL 耦合
3. **扩容要共享映射表** — session 存 Redis 了，映射表也得存

自包含令牌的代价是**不能主动吊销单个令牌**——但这一点通过"删 session"实现了：令牌指向 `sessionId`，session 删了令牌就失效。

**所以实际上是可以吊销的**：`authenticator.logout()` 删 session，令牌立刻失效。只是不能"吊销令牌但保留 session"。这个能力不需要。

---

## D8：为什么 CSRF 令牌单独一个

如果只用一个 `token`：

```text
攻击者页面 → 用户浏览器自动带 cookie 里的 token → 请求成功
```

CSRF 的本质是"浏览器自动携带凭证"。防御方式：**加一个浏览器不会自动携带的东西**。

`csrf` 令牌的策略：

- **不放 cookie** — 放页面 JS 变量里
- **恶意页面读不到** — 同源策略阻止跨域读 JS 变量
- **写请求必须带** — 服务端校验

这也是为什么 `source: HEADER` 比 `source: COOKIE` 更推荐——header 本来就不会自动携带。

---

## D9：为什么 `verifyCsrf` 需要 `sessionId`

```java
verifyCsrf(secret, csrf, sessionId, maxAgeSeconds)
```

CSRF 令牌绑定了 `sessionId`：

```text
csrf = Base64(sessionId) . Base64(timestamp) . Base64(MAC(sessionId + timestamp))
```

这样**一个用户的 CSRF 令牌不能用于另一个用户**。

如果 CSRF 令牌不绑定会话，攻击者只要拿到任意一个合法 CSRF 令牌，就能配合任意用户的会话使用。

---

## D10：为什么不绑定安全框架

`web4j-core` 里没有 Spring Security 的类型，MVC 层只做"从请求取凭证"。

**替代方案**：绑定 Spring Security，Shiro 用独立模块。

**否掉的原因**：

1. 有大量 Shiro 用户——Shiro 在某些场景（如需要简单权限表达式）仍然流行
2. 有些项目**两个都不用**（网关层做了认证，应用层只要"取用户 ID"）
3. 绑定后 `web4j-core` 会引入 Spring Security 依赖，想用 `SessionTokenUtil` 单独做令牌验证的场景被拖累

现在的分层：

```text
core      会话模型 + 令牌工具（无框架）
mvc       从请求取凭证（纯 Spring MVC）
security  Spring Security 适配
shiro     Shiro 适配
```

---

## D11：为什么 starter 三个互斥

`web4j-spring-security-starter` 和 `web4j-spring-shiro-starter` 都提供"认证过滤器"，同时引用的后果：

- 两个 Filter 都注册，请求被处理两次
- `SecurityContextHolder` 和 `Subject` 是两套上下文
- `Web4jAuthenticator` 被调用两次（多一次 session 查询）

**没有自动检测并报错**——技术上可以做（`@ConditionalOnMissingBean` 相互排除），但那样会让"我想两个都用"的人困惑。

文档里说明，让使用者自己选。

---

## D12：为什么 `MAX_SIZE = 500`

```java
public record PageQuery(int page, int size) {
    public static final int MAX_SIZE = 500;
}
```

防止 `?size=999999` 把数据库拖垮。

**为什么是 500 不是 100**：

- 有些导出场景确实需要一次拿几百条
- 500 条 × 每条 1KB = 500KB 响应，还在可接受范围
- 前端表格一页显示 500 行很少见，但如果需要（如打印），不该拦

超过 500 的需求应该走"导出接口"而不是"分页接口"，因为两者的实现不同（导出要流式）。

---

## D13：为什么内部调用签名覆盖 `path`

```text
signature = HMAC(secret, method + path + timestamp + body)
```

如果只签 `body`，攻击者可以把同一个请求转发到别的接口：

```text
POST /orders/123/cancel   body={"reason":"x"}   ← 正常
POST /users/456/delete    body={"reason":"x"}   ← 重放，body 相同但接口不同
```

签了 `path` 后，转发到别的路径会导致签名不匹配。

同理签 `method` 防止 GET/POST 互换。

---

## D14：为什么内部调用时效只有 30 秒

```yaml
web4j:
  security:
    internal:
      max-age-seconds: 30
```

内部调用是**机器对机器**，不需要人工操作的时间窗。

30 秒足够覆盖：

- 网络延迟（通常 < 1 秒）
- 时钟偏差（NTP 同步后 < 1 秒）
- 请求排队（高负载下可能几秒）

短时效大幅降低了重放窗口。如果集群时钟偏差大，会误判过期——这时应该先修时钟同步，而不是放宽时效。

---

## D15：为什么用 `@HttpExchange` 而不是自定义注解

Spring 6.1 的 `@HttpExchange` / `@GetExchange` / `@PostExchange` 是标准抽象，`RestClient` 和 `WebClient` 都支持。

用标准注解的好处：

- 不需要学一套新的
- 用户可以直接用 Spring 的 `HttpServiceProxyFactory`（不用 web4j）
- 未来 Spring 增强这个抽象时自动受益

`web4j` 只加了 `@MicroServiceClient`（服务名解析）和内部调用签名，HTTP 语义完全交给 Spring。

---

## D16：为什么 `PageQuery` 在 core 而不是 mvc

`PageQuery` 不依赖 Spring 的任何类型：

```java
public record PageQuery(int page, int size) {
    public static PageQuery of(Integer page, Integer size);
    public PageMeta toMeta(long totalRecords);
    public int offset();
}
```

所以放在 `web4j-core`。这样：

- 非 Web 场景（定时任务分页扫表）也能用
- 不引 Spring Web 的项目也能用

`toMeta` 返回 `standard4j` 的 `PageMeta`，依赖方向是 `web4j-core → standard4j`，不引入新依赖。

---

## 相关文档

- [ARCHITECTURE.md](ARCHITECTURE.md) — 总体架构
- [MVC.md](MVC.md) — 响应包装与异常映射
- [SESSION.md](SESSION.md) — 令牌与会话
- [SECURITY.md](SECURITY.md) / [SHIRO.md](SHIRO.md) — 两套安全框架
- [CLIENT.md](CLIENT.md) — 声明式客户端
