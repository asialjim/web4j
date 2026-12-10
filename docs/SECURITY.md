# Spring Security 集成（`web4j-spring-security`）

把 `web4j` 的会话令牌接入 Spring Security 的认证链。

---

## 接入方式

```java
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain chain(HttpSecurity http,
                              Web4jAuthenticationFilter web4jFilter) throws Exception {
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/public/**").permitAll()
                .anyRequest().authenticated())
            .addFilterBefore(web4jFilter, AnonymousAuthenticationFilter.class)
            .csrf(AbstractHttpConfigurer::disable);      // CSRF 由 web4j 的 csrf 令牌管

        return http.build();
    }
}
```

**关键两行**：

- `addFilterBefore(web4jFilter, AnonymousAuthenticationFilter.class)` — 在匿名过滤器之前插入
- `csrf().disable()` — 关掉 Spring Security 的 CSRF，因为 `web4j` 有自己的双令牌机制

---

## 认证链：Filter → AuthenticationManager → Provider

```text
请求
  │
  ▼  Web4jAuthenticationFilter（OncePerRequestFilter）
  │  ① 从请求取凭证（header 或 cookie）
  │  ② 判断是否写方法 → 决定要不要校验 CSRF
  │  ③ authenticationManager.authenticate(Web4jAuthenticationToken.unauthenticated(...))
  │
  ▼  ProviderManager（Spring Security）
  │  遍历所有 AuthenticationProvider，谁 supports() 谁处理
  │
  ▼  Web4jAuthenticationProvider（本模块注册）
  │  调 Web4jAuthenticator.authenticate(credentials, verifyCsrf)
  │  返回 Web4jAuthenticationToken.authenticated(session)
  │
  ▼  SecurityContextHolder.setAuthentication(...)
     Web4jSessionContext.set(request, session)
```

### 为什么走 `AuthenticationManager` 而不是直接调 `Web4jAuthenticator`

早期实现是 Filter 直接调 authenticator 再 `SecurityContextHolder.setAuthentication(...)`。效果一样，但代价有两个：

**① 无法与其它认证方式并存。** 想加"用户名密码登录"，得再写一个 Filter 并手动排优先级。

**② 触发 `UserDetailsServiceAutoConfiguration`。** 它的条件是
`@ConditionalOnMissingBean({AuthenticationManager, AuthenticationProvider, UserDetailsService, AuthenticationManagerResolver})`——四个都没有时，Spring Boot 会建一个内存用户 `user` + 随机密码，启动日志里 WARN 打印：

```text
Using generated security password: e017e72d-240c-4641-a5ef-b142b681e5e9
```

这个用户既不是你的账号体系，也无法登录（密码每次启动都变），纯噪音。

**注册了 `Web4jAuthenticationProvider` 之后，条件不满足，WARN 自然消失**——不需要在 `application.yml` 里 `exclude` 自动配置。这是根治和治标的区别。

### `Web4jAuthenticationProvider`

```java
public class Web4jAuthenticationProvider implements AuthenticationProvider {

    public Authentication authenticate(Authentication authentication) {
        Web4jAuthenticationToken token = (Web4jAuthenticationToken) authentication;
        Web4jSession session = authenticator.authenticate(
                (SessionToken) token.getCredentials(), token.isVerifyCsrf());
        return Web4jAuthenticationToken.authenticated(session);
    }

    public boolean supports(Class<?> authentication) {
        return Web4jAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
```

**异常转换**：`Web4jAuthenticator` 抛的是 `standard4j` 的 `BusinessException`，Provider 转成 Spring Security 的 `AuthenticationException`：

| 情况 | 转换后 |
|---|---|
| 账号禁用（错误码含 `DISABLED`） | `DisabledException` |
| 其它业务错误 | `BadCredentialsException`（原异常挂在 cause） |

**`cause` 必须保留**——Filter 靠它把原始 `BusinessException` 写进 `FilterFailureAttributes`，最终响应才能给出正确的业务码和状态码（如 CSRF 失败是 403）。

### `AuthenticationManager` 为什么自己声明

Spring Security 的 `AuthenticationManager` 由 `AuthenticationConfiguration` 在 `@EnableWebSecurity` 生效后才创建。本模块只提供 `SecurityFilterChain` 的 `@Bean`，没开 `@EnableWebSecurity`，所以容器里没有它——直接注入会启动失败：

```text
required a bean of type 'AuthenticationManager' that could not be found
```

所以显式建一个 `ProviderManager`：

```java
@Bean
@ConditionalOnMissingBean
public AuthenticationManager web4jAuthenticationManager(ObjectProvider<AuthenticationProvider> providers) {
    return new ProviderManager(providers.orderedStream().toList());
}
```

用 `ObjectProvider` 延迟取而非直接注入 `List`，避免与自己注册的 Provider 形成构造期依赖。

### `Web4jAuthenticationFilter`

```java
public class Web4jAuthenticationFilter extends OncePerRequestFilter {
    public Web4jAuthenticationFilter(AuthenticationManager authenticationManager,
                                     Web4jCredentialExtractor extractor);
}
```

### 流程

```text
请求进来
    │
    ▼  Web4jCredentialExtractor
    │  从 header / cookie 取 token + csrf
    │
    ├─ 没有 token → 不做认证，放行（匿名过滤器后续处理）
    │
    ▼  Web4jAuthenticator.authenticate(token, isWriteMethod)
    │  ├─ 验签
    │  ├─ 检查时效
    │  ├─ 加载 session
    │  └─ 写操作额外验 CSRF
    │
    ├─ 失败 → 抛异常，由 AuthenticationEntryPoint 处理
    │
    ▼  SecurityContextHolder.setAuthentication(...)
    ▼  放行
```

### 为什么没有 token 就放行

不是所有请求都需要认证。`permitAll()` 的路径（登录接口本身、健康检查、静态资源）不应该因为没带 token 就被拦。

"这个路径是否需要认证"由 `authorizeHttpRequests` 决定，Filter 只负责"如果有 token 就认出来"。

### 认证失败的异常处理

Filter 捕获到异常后，**只把原始 `BusinessException` 写进 `FilterFailureAttributes`**：

```java
catch (Throwable e) {
    Throwable cause = e.getCause();
    if (Objects.nonNull(cause))
        request.setAttribute(FilterFailureAttributes.FAILURE, cause);
    SecurityContextHolder.clearContext();
}
```

为什么不是直接写 `e`：`AuthenticationException` 没有对应的 `ThrowableMapper`，写进去会被兜底成 **500**。而它的 `cause` 是 `BusinessException`——带着 `ResCode`，能给出正确的状态码。

没有 cause 时（Provider 直接抛的 `BadCredentialsException`）什么都不写，让 `AuthenticationEntryPoint` 用 `LOGIN_REQUIRED` 兜底成 **401**。

实测：

| 场景 | 状态码 | 业务码 |
|---|---|---|
| 登录成功 | 200 | `0` |
| 未登录访问受保护接口 | 401 | `W4J.SESSION.LOGIN.REQUIRED` |
| 登出后继续用旧 token | 401 | `W4J.SESSION.LOGIN.REQUIRED` |
| 写请求不带 CSRF | **403** | `W4J.SESSION.CSRF.INVALID` |

### 加第二种认证方式

这是走 `AuthenticationProvider` 体系的主要收益。想加"用户名密码登录"：

```java
@Bean
public AuthenticationProvider passwordProvider(UserDetailsService uds, PasswordEncoder enc) {
    DaoAuthenticationProvider p = new DaoAuthenticationProvider(uds);
    p.setPasswordEncoder(enc);
    return p;
}
```

Spring Security 自动把两个 Provider 串进 `ProviderManager`：

```text
Web4jAuthenticationToken  →  Web4jAuthenticationProvider（令牌）
UsernamePasswordAuthenticationToken → DaoAuthenticationProvider（用户名密码）
```

互不干扰，不需要改 Filter。**`UserDetailsService` 该出现在这里**——它被 `DaoAuthenticationProvider` 消费，而不是被 `web4j` 消费。

### 写方法的判定

```java
boolean isWrite = !("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method));
```

写方法（POST / PUT / DELETE / PATCH）需要 CSRF 校验。读方法不需要——因为它们应该是幂等的，CSRF 攻击读数据价值不大（且同源策略已经挡住大部分）。

---

## `Web4jCredentialExtractor`

```java
@Bean
@ConditionalOnMissingBean
public Web4jCredentialExtractor web4jCredentialExtractor(Web4jProperties props) {
    // 按 props.security.session.source 决定从 header 还是 cookie 取
}
```

配置：

```yaml
web4j:
  security:
    session:
      token-key: x-web4j-token
      csrf-key: x-web4j-csrf
      source: HEADER          # HEADER | COOKIE
```

| `source` | 取法 |
|---|---|
| `HEADER` | `request.getHeader("x-web4j-token")` |
| `COOKIE` | `request.getCookies()` 里找同名 cookie |

### 推荐用 HEADER

Cookie 的问题：

- 浏览器自动携带 → CSRF 风险（所以才需要 `csrf` 令牌）
- 跨域配置麻烦（`SameSite`、`Secure`、`Domain`）
- 子域名会互相干扰

Header 需要前端 JS 主动设置，天然避开自动携带的问题。代价是前端要存 token（localStorage / 内存）。

---

## `Web4jAuthenticationToken`

```java
public class Web4jAuthenticationToken extends AbstractAuthenticationToken {
    // principal 是 Web4jSession
}
```

`SecurityContextHolder.getContext().getAuthentication().getPrincipal()` 拿到的就是 `Web4jSession`：

```java
@GetMapping("/me")
public User me(Authentication auth) {
    Web4jSession session = (Web4jSession) auth.getPrincipal();
    return userService.find(session.getUserid());
}
```

---

## `Web4jAccessDeniedHandler`

`authorizeHttpRequests` 拒绝时（403）调用。返回统一格式：

```json
{ "success": false, "status": 403, "code": "W4J.ACCESS.DENIED", "message": "无权访问", "data": null }
```

---

## `Web4jAuthenticationEntryPoint`

未认证时（401）调用：

```json
{ "success": false, "status": 401, "code": "W4J.SESSION.LOGIN.REQUIRED", "message": "登录状态已失效，请重新登录", "data": null }
```

两者的存在意义：**让 Security 的失败响应和 `ExceptionAdvice` 的格式一致**。否则前端要处理两种错误格式：

- Controller 抛异常 → `Result` 结构
- Security 拦截 → Spring Security 默认的空 body + 状态码

---

## `Web4jSecurityCustomizer`

```java
@FunctionalInterface
public interface Web4jSecurityCustomizer {
    void customize(HttpSecurity http) throws Exception;
}
```

如果 `web4j` 的自动配置想注册一些默认的 Security 规则，通过这个接口暴露定制点。业务方可以：

```java
@Bean
Web4jSecurityCustomizer myCustomizer() {
    return http -> http.sessionManagement(s -> s.sessionCreationPolicy(STATELESS));
}
```

**没有用 `@ConditionalOnBean(SecurityFilterChain.class)` 之类的条件**——非 Boot 模块里不该有 `@ConditionalOn*` 注解。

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
      source: HEADER
      permit-all:
        - /public/**
        - /actuator/health
    access:
      # 访问控制（见 Web4jProperties.Access）
```

### `secret`

会话令牌和 CSRF 令牌共用密钥。**至少 16 字节**，否则 `Web4jAuthenticator` 构造失败。

从环境变量或 KMS 注入，**不要提交到仓库**。

### `max-age-seconds`

令牌有效期。默认 30 分钟。

设计考量：

| 时长 | 安全 | 体验 |
|---|---|---|
| 5 分钟 | 高 | 频繁重登，用户烦 |
| 30 分钟 | 中 | 合理 |
| 7 天 | 低 | 长期不用登录 |

**注意**：这是**令牌**的时效，不是**会话**的时效。会话的 TTL 由 `SessionStore.ttl()` 决定。

两者的关系：

```text
令牌有效期 30 分钟 → 30 分钟后令牌失效，但会话数据可能还在
会话 TTL 2 小时   → 2 小时后会话数据被清掉
```

如果令牌有效期 < 会话 TTL，用户需要"续签"（用有效会话换新令牌）。`web4j` 不提供自动续签——那需要前端配合（在令牌快过期时调刷新接口）。

---

## 完整示例

```java
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain chain(HttpSecurity http,
                              Web4jAuthenticationFilter web4jFilter) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login", "/public/**").permitAll()
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .addFilterBefore(web4jFilter, AnonymousAuthenticationFilter.class)
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(new Web4jAuthenticationEntryPoint())
                .accessDeniedHandler(new Web4jAccessDeniedHandler()));

        return http.build();
    }
}
```

`SessionCreationPolicy.STATELESS` 表示**不用 Spring Security 自己的 `HttpSession`**——会话由 `web4j` 的 `SessionStore` 管。

---

## 相关文档

- [SESSION.md](SESSION.md) — 令牌与会话模型
- [MVC.md](MVC.md) — `Web4jAuthFilter`（非安全框架场景）
- [SHIRO.md](SHIRO.md) — Shiro 的对应集成
- [ARCHITECTURE.md](ARCHITECTURE.md) — 总体架构
