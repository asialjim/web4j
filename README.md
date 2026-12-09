# web4j

把 [standard4j](../standard4j) 的 `Result` / `ResCode` / 异常体系落到 Web 层，
并提供一整套**微服务内部调用**的约定。

面向 Spring Boot 4 / Spring Framework 7 / JDK 17+。

## 解决什么问题

| 痛点 | web4j 的做法 |
|---|---|
| 每个 Controller 自己拼 `Result` | `ResponseAdvice` 统一包装，三套机制可以跳过 |
| 异常各自处理，前端拿到的格式五花八门 | `ExceptionMappingResolver` + `ThrowableMapper` SPI，8 个内置映射 |
| 服务间调用要额外约定错误格式 | 内部调用固定 HTTP 200 + `x-res-*` 头，业务失败不当成传输故障 |
| 换安全框架要改业务代码 | 三条认证路径（自建 / Security / Shiro）都往 `Web4jSessionContext` 放会话 |
| 声明式 HTTP 客户端要手工装配 | `@HttpExchange` + `Web4jClientRegistrar` 自动扫描注册 |

## 模块

```text
web4j-core                      纯逻辑：Result 包装、异常映射 SPI、会话令牌、内部调用常量
web4j-spring-mvc                Web 层：ResponseAdvice / ExceptionAdvice / Web4jAuthFilter / Web4jProperties
web4j-spring-security           Spring Security 适配：Filter / Token / EntryPoint / Handler
web4j-spring-shiro              Shiro 适配：Realm / Filter
web4j-spring-client             HTTP 客户端抽象：HttpExchangeAdapterFactory SPI + 扫描注册
web4j-spring-client-restclient  RestClient 实现
web4j-spring-client-webclient   WebClient 实现
web4j-spring-mvc-starter        装配 web4j-spring-mvc
web4j-spring-security-starter   装配 web4j-spring-security
web4j-spring-shiro-starter      装配 web4j-spring-shiro
```

**依赖方向**：只有 `web4j-core` 被所有模块依赖，它自己不依赖任何 Web / Spring Boot 组件。

## 快速开始

### 1. 只引 MVC（不引安全框架）

```xml
<dependency>
    <groupId>com.asialjim.web4j</groupId>
    <artifactId>web4j-spring-mvc-starter</artifactId>
</dependency>
```

```java
@RestController
public class DemoController {

    @GetMapping("/hello")
    public String hello() {
        return "hi";                    // 自动包装成 Result
    }

    @GetMapping("/me")
    public Result<Map<String, Object>> me(HttpServletRequest request) {
        Web4jSession session = Web4jSessionContext.require(request);   // 没登录抛 401
        return Result.ok(Map.of("userid", session.getUserid()));
    }
}
```

### 2. 引 Spring Security

```xml
<dependency>
    <groupId>com.asialjim.web4j</groupId>
    <artifactId>web4j-spring-security-starter</artifactId>
</dependency>
```

starter 会自动生成 `SecurityFilterChain`：STATELESS、CSRF 关闭（由 `SessionTokenUtil` 负责）、
`web4j.access.permit-all` 之外一律需要登录。

想加自己的 Filter：

```java
@Bean
public Web4jSecurityCustomizer auditFilterCustomizer(MyAuditFilter auditFilter) {
    return http -> http.addFilterAfter(auditFilter, BearerTokenAuthenticationFilter.class);
}
```

### 3. 引 Shiro

```xml
<dependency>
    <groupId>com.asialjim.web4j</groupId>
    <artifactId>web4j-spring-shiro-starter</artifactId>
</dependency>
```

基于官方 `shiro-spring-boot-web-starter`，web4j 只补 `Realm` 和 `Filter`。

## 配置

```yaml
web4j:
  internal:
    # 内部调用签名的共享密钥（Base64）。空 = 关闭内部调用识别
    secret: ${WEB4J_INTERNAL_SECRET:}
    max-age-seconds: 30

  session:
    # 会话凭证签名密钥（Base64，至少 16 字节）。空 = 不启用会话认证
    secret: ${WEB4J_SESSION_SECRET:}
    token-key: x-web4j-token
    csrf-key: x-web4j-csrf

  access:
    # 无需登录的路径。名单外的全部需要登录——没有第三档
    permit-all: [ /login, /health, /actuator/** ]
    # 凭证来源，只影响基础认证（Web4jAuthFilter）
    source: header          # header / cookie
```

**`web4j.session.secret` 与 `web4j.internal.secret` 必须从外部注入**，不要写进代码库。
`demo4j` 里为方便直接跑起来硬编码了，生产环境不要照抄。

## 需要你自己提供的东西

### `SessionStore`

web4j 不提供 `SessionStore` 的实现——"会话存哪"是部署决定。没有它，会话认证不会启用
（启动日志会 warn）。

`demo4j/web4j-demo/web4j-demo-common` 里有一个 Redis 版参考实现。

```java
@Bean
SessionStore<Web4jSession> sessionStore(StringRedisTemplate redis) {
    return new RedisSessionStore(redis, Duration.ofMinutes(30));
}
```

## 内部调用协议

微服务之间调用时，服务端**固定返回 HTTP 200**，真实状态码与业务码放进 `x-res-*` 头。
目的是让容器、网关、Sidecar 的"非 2xx 即故障"判断不误伤业务失败。

```text
x-res-status   真实状态码
x-res-code     业务码
x-res-msg      错误消息（Base64，中文和换行不能直接进 HTTP 头）
```

请求侧带 `x-internal-key` + `x-internal-sig`，签名内容是 `key + "\n" + method + "\n" + path`——
绑定 method 和 path 是为了让泄露的凭证无法被拿去调用别的接口。

**分页信息不进响应头**。分页是业务语义，应该由返回类型显式表达
（`Result<List<T>>` 或你自己的 `Page<T>`），而不是让框架从 `List` 自动包装。

## 声明式客户端

```java
// 微服务客户端：走负载均衡 + 内部调用签名
@MicroServiceClient("order-service")
@HttpExchange("/api/order")
public interface OrderClient {
    @GetExchange("/{id}")
    Result<Order> findById(@PathVariable("id") Long id);
}

// 普通客户端：直连，不签名
@HttpExchange(url = "${services.wechat.url}")
public interface WechatClient {
    @GetExchange("/cgi-bin/token")
    Result<TokenRes> token(@RequestParam("appid") String appid);
}
```

```java
@Configuration
@EnableWeb4jClients(basePackages = "com.example.api.client")
public class ClientConfig {}
```

`@MicroServiceClient` 需要 classpath 上有 Spring Cloud LoadBalancer
（`spring-cloud-starter-loadbalancer`）。普通客户端不需要。

`@HttpExchange(url = "${...}")` 里的占位符由 `PlaceholderResolvingUriBuilderFactory`
在 URI 展开前解析——Spring 自己不会处理 `${}`，直接写会当成模板变量报
`Map has no value for 'xxx'`。

## 响应包装：默认全包，命中这些就跳过

1. 标了 `@IgnoreWrapResult`（类或方法）
2. 返回值已经是 `Result`——避免双层包装
3. `ResponseEntity`——自带状态码与响应头
4. `StreamingResponseBody` / `ResponseBodyEmitter`——流式响应
5. `@Async` 方法——返回值在别的线程里产出
6. `produces = text/event-stream`——SSE 长连接
7. 转换器是二进制 / 图片 / Protobuf / XML 源——响应体不是 JSON，包不进 `Result`

判定全部集中在 `ResponseAdvice.supports()`，`beforeBodyWrite` 只负责执行。

## 异常映射

`ThrowableMapper<T>` 是 SPI，`ExceptionMappingResolver` 按"先精确类型、再沿父类向上"查找。

```java
@Component
public class MyExceptionMapper implements ThrowableMapper<MyException> {

    @Override
    public Class<MyException> throwClass() {
        return MyException.class;
    }

    @Override
    public <R> ExceptionMapping<R> doMapping(MyException ex) {
        return new ExceptionMapping<>(409, Result.fail(MyResCode.CONFLICT, ex.getMessage()));
    }
}
```

order 三档：`CUSTOM_ORDER = 0`（使用方，默认）/ `BUILT_IN_ORDER = MAX - 1`（内置）/
`FALLBACK_ORDER = MAX`（兜底）。注册同类型策略自动优先，不需要 `@Primary`。

## 开发

```bash
mvn -Dmaven.repo.local=<可写仓库> clean test
```

本机 `~/.m2` 是只读的，构建时必须指定一个可写的本地仓库。

完整的可运行示例见 [demo4j](../demo4j)。
