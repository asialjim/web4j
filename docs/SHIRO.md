# Shiro 集成（`web4j-spring-shiro`）

把 `web4j` 的会话令牌接入 Apache Shiro 的认证链。

---

## 与 Spring Security 的差异

| | Spring Security | Shiro |
|---|---|---|
| 认证入口 | `Filter` + `AuthenticationManager` | `Realm` + `AuthenticatingFilter` |
| 权限表达 | `authorizeHttpRequests` | `filterChainDefinitions` 字符串 |
| 上下文 | `SecurityContextHolder` | `SecurityUtils.getSubject()` |
| 会话 | 自己的 `HttpSession` | 自己的 `SessionManager` |

`web4j` 两套都支持，但它们**互斥**——一个应用只该引一个。

---

## 三个类

```text
Web4jShiroToken      AuthenticationToken 实现，包装 SessionToken
Web4jShiroRealm      AuthorizingRealm，调 Web4jAuthenticator 完成认证
Web4jShiroFilter     AuthenticatingFilter，从请求取凭证构造 token
```

### `Web4jShiroToken`

```java
public record Web4jShiroToken(SessionToken sessionToken, boolean verifyCsrf)
        implements AuthenticationToken {

    @Override public Object getPrincipal() { return sessionToken.token(); }
    @Override public Object getCredentials() { return sessionToken.csrf(); }
}
```

Shiro 的 `AuthenticationToken` 只需要 `principal` 和 `credentials`。这里：

- `principal` = 会话令牌（用来识别是谁）
- `credentials` = CSRF 令牌（用来验证）

`verifyCsrf` 标志决定 `Realm` 要不要校验 CSRF。

### `Web4jShiroRealm`

```java
public class Web4jShiroRealm extends AuthorizingRealm {

    @Override
    public boolean supports(AuthenticationToken token) {
        return token instanceof Web4jShiroToken;
    }

    @Override
    protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) {
        Web4jShiroToken t = (Web4jShiroToken) token;
        Web4jSession session = authenticator.authenticate(t.sessionToken(), t.verifyCsrf());
        return new SimpleAuthenticationInfo(session, t.getCredentials(), getName());
    }
}
```

**认证逻辑全在 `Web4jAuthenticator` 里**，`Realm` 只是适配层——把 Shiro 的 token 转成 `web4j` 的 `SessionToken`，再把返回的 `Web4jSession` 包成 `AuthenticationInfo`。

好处：认证规则只有一处实现，两套框架行为一致。

### `Web4jShiroFilter`

```java
public class Web4jShiroFilter extends AuthenticatingFilter {
    public static final String NAME = "web4j";

    public Web4jShiroFilter(Web4jCredentialExtractor extractor) { ... }
}
```

`NAME = "web4j"` 是**过滤器名**，写在 `filterChainDefinitions` 里用：

```text
web4j = com.asialjim.web4j.shiro.Web4jShiroFilter
```

如果 name 不匹配，配置里写了 `web4j: anon` 也不会生效——Shiro 找不到这个名字的过滤器就静默忽略。这是最常见的"配了但没效果"的原因。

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
  shiro:
    filter-chain:
      "/login": anon
      "/public/**": anon
      "/admin/**": web4j, roles[admin]
      "/**": web4j
```

`filter-chain` 是 `Map<String, String>`，顺序保留（`LinkedHashMap`）——**Shiro 按声明顺序匹配，第一个匹配的生效**。

所以更具体的路径要放在前面：

```yaml
"/admin/users": web4j, roles[admin]     # 先匹配这个
"/admin/**": web4j                       # 再匹配这个
"/**": web4j                             # 兜底
```

---

## 完整示例

```java
@Configuration
public class ShiroConfig {

    @Bean
    public Realm web4jRealm(Web4jAuthenticator authenticator) {
        Web4jShiroRealm realm = new Web4jShiroRealm(authenticator);
        realm.setCredentialsMatcher(new AllowAllCredentialsMatcher());
        // ↑ 令牌验证已在 Web4jAuthenticator 里做了，Realm 不需要再比密码
        return realm;
    }

    @Bean
    public ShiroFilterFactoryBean shiroFilter(SecurityManager securityManager,
                                              Web4jCredentialExtractor extractor) {
        ShiroFilterFactoryBean bean = new ShiroFilterFactoryBean();
        bean.setSecurityManager(securityManager);

        Map<String, Filter> filters = new HashMap<>();
        filters.put(Web4jShiroFilter.NAME, new Web4jShiroFilter(extractor));
        bean.setFilters(filters);

        Map<String, String> chains = new LinkedHashMap<>();
        chains.put("/login", "anon");
        chains.put("/public/**", "anon");
        chains.put("/**", Web4jShiroFilter.NAME);
        bean.setFilterChainDefinitionMap(chains);

        return bean;
    }
}
```

### `AllowAllCredentialsMatcher` 为什么必要

Shiro 的 `AuthorizingRealm` 默认会拿 `credentials` 做比对（通常是密码哈希比对）。

`web4j` 的 `Web4jShiroToken.getCredentials()` 返回的是 CSRF 令牌——它已经在 `Web4jAuthenticator.authenticate(token, verifyCsrf)` 里校验过了。再让 Shiro 比一次会失败。

所以要用 `AllowAllCredentialsMatcher` 跳过 Shiro 的比对。**注意**：这意味着**不能**把 `Web4jShiroRealm` 和密码认证混用——它只做令牌认证。

---

## 在业务代码里拿会话

```java
Subject subject = SecurityUtils.getSubject();
Web4jSession session = (Web4jSession) subject.getPrincipal();
String userid = session.getUserid();
```

或者用注解：

```java
@RequiresPermissions("user:read")
@GetMapping("/users/{id}")
public User get(@PathVariable Long id) { ... }
```

`@RequiresPermissions` 走 `Web4jShiroRealm.doGetAuthorizationInfo()`——**当前实现返回空权限集**，需要业务方扩展。

---

## 一个应用同时用两套？

**不要。**

`web4j` 的两个适配模块共用 `Web4jAuthenticator` 和 `Web4jCredentialExtractor`，但：

- 两个框架都会注册自己的 Filter，请求会被处理两次
- `SecurityContextHolder` 和 `Subject` 是两套上下文，业务代码不知道读哪个
- `Web4jAuthenticationFilter` 和 `Web4jShiroFilter` 对"哪些方法要验 CSRF"的判断虽然一致，但重复执行会浪费

选一个。

---

## 相关文档

- [SESSION.md](SESSION.md) — 令牌与会话模型
- [SECURITY.md](SECURITY.md) — Spring Security 的对应集成
- [ARCHITECTURE.md](ARCHITECTURE.md) — 总体架构
