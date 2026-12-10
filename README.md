# web4j

> 把 Web 层反复重写的那部分做成约定：**统一响应包装**、**异常到错误码的映射**、**无状态会话令牌**、**服务间内部调用签名**、**声明式 HTTP 客户端**。

Spring Boot 项目里，这些东西每个项目都要写一遍，且每次都略有不同——响应体字段名不一样、异常处理漏几个类型、内部调用签名各写一套。`web4j` 把它们固定下来。

**不绑定安全框架**：Spring Security 和 Shiro 都能用，也可以都不用。

---

## 它解决什么问题

| 你本来会这么干 | 问题 |
|---|---|
| 每个 Controller 手动 `return Result.ok(data)` | 漏一个就返回裸对象，前端解析失败 |
| `@ExceptionHandler` 写十几种异常 | 新增异常类型时忘了加，落到默认 500 且泄露堆栈 |
| 自己写 Session 表 + Redis 存储 | 每次都要处理 TTL、并发、CSRF |
| 服务间调用直接传 token | 内部接口暴露在公网时无防护 |
| `RestTemplate` 手写 URL 拼接 | 地址变化要改代码，没有类型检查 |

---

## 特性

**统一响应包装** — `@RestController` 的返回值自动包成 `standard4j` 的 `Result<T>`，三种跳过机制应对特殊情况

**异常映射体系** — `Throwable` 按类型分级映射到 `ResCode`，`VirtualMachineError` 单独处理（不能吞）

**无状态会话令牌** — `SessionToken` 是 HMAC 签名的自包含凭证，服务端只存 session 数据不存令牌

**CSRF 双令牌** — 会话令牌 + CSRF 令牌分离，写操作校验后者

**内部调用签名** — 服务间调用带 HMAC 签名头，内部接口可拒绝无签名的请求

**声明式 HTTP 客户端** — `@MicroServiceClient` 接口自动生成实现，RestClient / WebClient 两套适配

**三套安全集成** — 只用 MVC、Spring Security、Shiro，任选

---

## 安装

```xml
<!-- 只要响应包装和异常处理 -->
<dependency>
    <groupId>com.asialjim</groupId>
    <artifactId>web4j-spring-mvc-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 加 Spring Security -->
<dependency>
    <groupId>com.asialjim</groupId>
    <artifactId>web4j-spring-security-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 或加 Shiro -->
<dependency>
    <groupId>com.asialjim</groupId>
    <artifactId>web4j-spring-shiro-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

三个 starter 互斥，选一个。都不引也能用 `web4j-spring-mvc`（不用 starter 自动配置）。

---

## 快速开始

### 场景一：只要响应包装

```java
@RestController
public class UserController {

    @GetMapping("/users/{id}")
    public User get(@PathVariable Long id) {
        return userService.findById(id);         // 返回裸对象
    }
}
```

实际响应：

```json
{ "success": true, "status": 200, "code": "0", "message": "OK", "data": { "id": 1 } }
```

**Controller 不用改。** `ResponseAdvice` 自动包装 `@RestController` 的返回值。

### 跳过包装

三种方式，按粒度从细到粗：

```java
// ① 方法级：只跳过这一个方法
@IgnoreWrapResult
@GetMapping("/health")
public String health() { return "ok"; }

// ② 返回类型级：返回值本身就是 Result 时自动跳过
@GetMapping("/users")
public Result<List<User>> list() { return Result.ok(users); }

// ③ 响应头级：已设置的 Content-Type 不适配时跳过
//    （文件下载、SSE 流等）
```

### 场景二：异常自动映射

```java
// 业务代码照常抛
throw OrderErrorCode.ORDER_NOT_FOUND.ex();
```

响应：

```json
{ "success": false, "status": 404, "code": "B0101", "message": "订单不存在", "data": null }
```

映射规则（`standard4j` 的异常体系）：

```text
BusinessException   →  按自身的 ResCode（status 取自 getStatus()）
SystemException     →  按自身的 ResCode（通常 500）
VirtualMachineError →  单独处理，不吞（OOM、StackOverflow）
其它 Throwable      →  500，不泄露内部信息
```

**`VirtualMachineError` 单独处理**是因为 `OutOfMemoryError` / `StackOverflowError` 表示 JVM 已经不可信，不能按普通异常包装成 500 继续跑。

### 场景三：加 Spring Security

```yaml
web4j:
  security:
    session:
      secret: <至少 16 字节>
      max-age-seconds: 1800
```

```java
@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain chain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/public/**").permitAll()
                .anyRequest().authenticated());
        return http.build();
    }
}
```

`Web4jAuthenticationFilter` 从请求头读令牌、验签、加载会话，然后塞进 `SecurityContext`。

### 场景四：声明式客户端

```java
@MicroServiceClient("order-service")
public interface OrderClient {

    @GetExchange("/orders/{id}")
    Result<Order> findById(@PathVariable Long id);
}
```

```java
@EnableWeb4jClients
@SpringBootApplication
public class App { }
```

调用时自动：

- 拼接服务地址（从配置读）
- 加内部调用签名头
- 解包 `Result<T>`（`success=false` 时抛异常）

### 场景五：只用 Shiro

```xml
<dependency>
    <groupId>com.asialjim</groupId>
    <artifactId>web4j-spring-shiro-starter</artifactId>
</dependency>
```

`Web4jShiroRealm` 直接可用——它调 `Web4jAuthenticator` 完成令牌验证和会话加载。

---

## 模块

| 模块 | 内容 |
|---|---|
| `web4j-core` | 异常映射体系、`SessionStore` 契约、令牌工具、`PageQuery`、内部调用常量 |
| `web4j-spring-mvc` | `ResponseAdvice`、`ExceptionAdvice`、`Web4jAuthFilter`、`LogFilter` |
| `web4j-spring-mvc-starter` | MVC 自动配置 |
| `web4j-spring-security` | `SecurityFilterChain` 集成、`AuthenticationFilter` |
| `web4j-spring-security-starter` | Security 自动配置 |
| `web4j-spring-shiro` | `Realm`、`Filter` |
| `web4j-spring-shiro-starter` | Shiro 自动配置 |
| `web4j-spring-client` | 声明式客户端注册、内部调用签名 |
| `web4j-spring-client-restclient` | `RestClient` 适配 |
| `web4j-spring-client-webclient` | `WebClient` 适配 |

---

## 需要你提供

### `SessionStore`

```java
public interface SessionStore<S extends Web4jSession> {
    Duration ttl();
    S put(S session);
    S get(String sessionId);
    void remove(String sessionId);
    Set<String> putUserSessions(String userid, Set<String> sessionIds);
    Set<String> getUserSessions(String userid);
    void removeUserSessions(String userid);
}
```

**为什么库不自带实现**：会话存哪是部署决策。

- Redis（主流，多实例共享）
- 数据库（审计要求）
- 本地 Map（单机，重启丢失）
- 混合（本地 + Redis 两级）

`web4j` 只定义契约和 `Web4jAuthenticator` 的调用逻辑，存储实现由你提供。

### 密钥

```yaml
web4j:
  security:
    session:
      secret: <至少 16 字节>
```

用于签发会话令牌和 CSRF 令牌。**不提供默认值，缺失启动失败。**

---

## 设计取向

**不绑定安全框架。** `web4j-core` 里没有 Spring Security 的类型。MVC 层只做"从请求里取凭证"，至于凭证怎么验证、怎么放进上下文，由 Security 或 Shiro 适配层决定。

**失败要显式。** 密钥长度不够、`SessionStore` 为空、令牌被篡改——全部抛异常，不降级到"不验签"或"用默认密钥"。

**内部调用是独立通道。** 服务间调用的签名和用户令牌是两套机制。内部接口可以配置成"只接受签名请求"，这样即使暴露在公网也挡得住。

**响应包装默认开启。** 因为"忘一次就出错"的概率远高于"多包了一次"的代价。需要不包时必须显式声明——这样代码能自解释。

---

## 文档

| 文档 | 内容 |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 总体架构、模块分层、技术选型、数据流 |
| [docs/MVC.md](docs/MVC.md) | 响应包装、异常映射、过滤链、`PageQuery` |
| [docs/SESSION.md](docs/SESSION.md) | 会话令牌、CSRF、`SessionStore` 契约 |
| [docs/SECURITY.md](docs/SECURITY.md) | Spring Security 集成 |
| [docs/SHIRO.md](docs/SHIRO.md) | Shiro 集成 |
| [docs/CLIENT.md](docs/CLIENT.md) | 声明式客户端与内部调用协议 |
| [docs/DESIGN.md](docs/DESIGN.md) | 设计决策与取舍 |

---

## 构建

```bash
mvn test
```

---

## License

Apache License 2.0 — 见 [LICENSE](LICENSE)
