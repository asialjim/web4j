# 会话与令牌

`web4j-core` 的 `session` 包定义会话模型、令牌工具和存储契约。**不含实现**——会话存哪由你决定。

---

## 三个概念

```text
Web4jSession     会话数据（用户 ID、渠道信息、CSRF 等）
SessionToken     (token, csrf) 二元组，一对凭证
SessionStore     会话数据的存储契约
```

关系：

```text
登录时
  Web4jSession  ──put──→  SessionStore
        │                      ▲
        │                      │ get(sessionId)
        └──issue──→  SessionToken { token, csrf }
                            │
                            ▼  返回给客户端
                    客户端保存，后续请求带上
```

**服务端只存 `Web4jSession`，不存"令牌 → sessionId"的映射。** 因为 `sessionId` 编码在令牌自身里。

---

## `Web4jSession`

```java
@Data
public class Web4jSession implements Serializable {
    @Serial
    private static final long serialVersionUID = 4617201414586691754L;

    private String id;              // 会话 ID
    private String trace;           // 链路追踪 ID
    private String token;           // 令牌（可选存副本）
    private String csrf;            // CSRF 令牌
    private String userid;
    private String appid;
    private String chlUserCode;     // 渠道用户编码
    private String chlUserid;       // 渠道用户 ID
    private String chlSessionKey;   // 渠道会话密钥（如微信 session_key）
    private String chlUnionid;      // 渠道 unionid
}
```

### 为什么有 `chl*` 字段

`chl` = channel。第三方渠道（微信、支付宝、QQ）有各自的用户体系：

| 渠道 | 标识 |
|---|---|
| 微信小程序 | `openid`（应用内唯一）+ `unionid`（同主体下唯一） |
| 支付宝 | `user_id` |
| 自建账号 | 自定义 `userid` |

统一放在 `chl*` 前缀下，`userid` 留给系统自己的用户 ID。

`chlSessionKey` 是微信 `code2Session` 返回的会话密钥——用于解密 `getUserInfo` 的加密数据。**这个敏感值存在服务端会话里，不下发客户端。**

### `trace`

链路追踪 ID。请求进来时生成（或从 `X-Trace-Id` 头继承），写进会话，后续日志都带上。

### 为什么是可序列化的普通类而不是 record

会话可能存进 Redis（要序列化）、可能被继承扩展字段。record 不允许继承，且 Jackson 反序列化 record 需要额外处理。

---

## `SessionToken`

```java
public record SessionToken(String token, String csrf) { }
```

**两个令牌，职责分离**：

| | `token` | `csrf` |
|---|---|---|
| 用途 | 证明"已登录" | 证明"请求来自我的页面" |
| 存哪 | localStorage / cookie | 内存变量（不放 localStorage） |
| 有效期 | 长（如 30 分钟） | 短（如 30 秒，每次请求刷新） |
| 读请求需要 | 是 | **否** |
| 写请求需要 | 是 | **是** |

### 为什么 CSRF 令牌单独

如果只有 `token`，攻击者诱导用户访问恶意页面，页面自动发 POST 请求——浏览器会带上 cookie 里的 `token`，请求成功。

`csrf` 令牌**不放在 cookie 里**，而是放在页面 JavaScript 变量里。恶意页面读不到（同源策略），所以无法构造带正确 `csrf` 的请求。

```
读请求：只需要 token（幂等，不怕 CSRF）
写请求：token + csrf（防止跨站伪造）
```

---

## `SessionTokenUtil`

```java
public final class SessionTokenUtil {
    public static String newSessionId();
    public static SessionToken issue(byte[] secret, String sessionId);
    public static Optional<String> verifyToken(byte[] secret, String token, long maxAgeSeconds);
    public static Optional<String> verifyToken(String secret, String token, long maxAgeSeconds);
    public static boolean verifyCsrf(byte[] secret, String csrf, String sessionId, long maxAgeSeconds);
    public static boolean verifyCsrf(String secret, String csrf, String sessionId, long maxAgeSeconds);
}
```

### 令牌是自包含的

```text
token = Base64(sessionId) . Base64(timestamp) . Base64(MAC)
                │                │              │
             会话标识          签发时间        HMAC 覆盖前两段
```

`verifyToken` 的三步：

1. 拆段，验 MAC（常量时间比较）
2. 检查时间戳在 `maxAgeSeconds` 内
3. 返回 `sessionId`

**服务端不需要存令牌**。这也是为什么 `SessionStore` 只有 `put/get/remove`——存的是 session 数据，不是令牌映射。

### `verifyCsrf` 为什么需要 `sessionId`

```java
verifyCsrf(secret, csrf, sessionId, maxAgeSeconds)
```

CSRF 令牌绑定到具体会话：

```text
csrf = Base64(sessionId) . Base64(timestamp) . Base64(MAC(sessionId + timestamp))
```

验证时传入当前会话的 `sessionId`，MAC 不匹配就失败。这样**一个用户的 CSRF 令牌不能用于另一个用户**。

### 密钥要求

```java
if (secret.length < 16)
    throw new IllegalArgumentException("密钥至少 16 字节（128 bit）");
```

这个检查在 `Web4jAuthenticator` 构造函数里，不在 `SessionTokenUtil`——工具类不做隐式校验，认证器负责。

---

## `Web4jAuthenticator`

会话生命周期的统一入口。

```java
public class Web4jAuthenticator {
    public Web4jAuthenticator(SessionStore<Web4jSession> sessionStore, byte[] secret);

    public SessionToken login(Web4jSession session);
    public Web4jSession authenticate(SessionToken sessionToken);
    public Web4jSession authenticate(SessionToken sessionToken, boolean verifyCsrf);
    public void logout(SessionToken sessionToken);
}
```

### `login`

```java
Web4jSession session = new Web4jSession();
session.setUserid("10086");
session.setAppid("my-app");
// ... 业务填充

SessionToken token = authenticator.login(session);
// token.token()  → 给客户端
// token.csrf()   → 给页面 JS
```

内部做三件事：

1. 生成 `sessionId`（如果没有）
2. `sessionStore.put(session)` — 存会话
3. `SessionTokenUtil.issue(secret, sessionId)` — 签发令牌

### `authenticate`

```java
// 读请求：不校验 CSRF
Web4jSession session = authenticator.authenticate(token);

// 写请求：校验 CSRF
Web4jSession session = authenticator.authenticate(token, true);
```

失败时抛 `BusinessException`：

| 情况 | 错误码 | HTTP |
|---|---|---|
| 令牌无效 / 被篡改 / 过期 | `ILLEGAL_TOKEN` | 401 |
| CSRF 校验失败 | `ILLEGAL_CSRF` | 403 |
| 会话已不存在（登出、过期） | `LOGIN_REQUIRED` | 401 |

### `logout`

```java
authenticator.logout(token);
```

从 `SessionStore` 里删掉会话。令牌本身不需要处理——它指向的 `sessionId` 已经不存在了，下次验证时 `sessionStore.get()` 返回 `null`，抛 `LOGIN_REQUIRED`。

---

## `SessionStore` 契约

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

### 前四个：基本 CRUD

`ttl()` 返回会话有效期——具体实现用它设置 Redis 过期时间或数据库的 `expire_at`。

### 后三个：按用户索引

支持"踢掉某用户的全部会话"：

| 场景 | 用法 |
|---|---|
| 改密码后强制重登 | `removeUserSessions(userid)` |
| 封号 | 同上 |
| 查看某用户在线设备 | `getUserSessions(userid)` |

`putUserSessions` 的签名有点特别：

```java
Set<String> putUserSessions(String userid, Set<String> sessionIds);
```

**参数和返回值都是集合**——语义是"设置该用户的会话集合"，返回操作后的实际状态。用集合而非单个 `sessionId`，是因为 Redis 的 `SADD` 是集合操作，逐条加效率低。

### 实现示例：Redis

```java
public class RedisSessionStore implements SessionStore<Web4jSession> {

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Duration ttl;

    @Override public Duration ttl() { return ttl; }

    @Override
    public Web4jSession put(Web4jSession session) {
        String key = "sess:" + session.getId();
        redis.opsForValue().set(key, json.writeValueAsString(session), ttl);
        return session;
    }

    @Override
    public Web4jSession get(String sessionId) {
        String raw = redis.opsForValue().get("sess:" + sessionId);
        return raw == null ? null : json.readValue(raw, Web4jSession.class);
    }

    @Override
    public void remove(String sessionId) {
        redis.delete("sess:" + sessionId);
    }

    @Override
    public Set<String> putUserSessions(String userid, Set<String> sessionIds) {
        String key = "user-sess:" + userid;
        redis.delete(key);
        if (!sessionIds.isEmpty())
            redis.opsForSet().add(key, sessionIds.toArray(String[]::new));
        redis.expire(key, ttl);
        return sessionIds;
    }

    @Override
    public Set<String> getUserSessions(String userid) {
        Set<String> ids = redis.opsForSet().members("user-sess:" + userid);
        return ids == null ? Set.of() : ids;
    }

    @Override
    public void removeUserSessions(String userid) {
        Set<String> ids = getUserSessions(userid);
        if (!ids.isEmpty())
            redis.delete(ids.stream().map(id -> "sess:" + id).toList());
        redis.delete("user-sess:" + userid);
    }
}
```

### 不提供实现的原因

会话存哪是**部署决策**：

| 存储 | 适用 | 代价 |
|---|---|---|
| Redis | 多实例、高性能 | 引入 Redis 依赖 |
| 数据库 | 审计要求、会话可查 | 性能较低 |
| 本地 Map | 单机、开发 | 重启丢失、不能扩容 |
| 两级（本地 + Redis） | 高频读、低延迟 | 实现复杂 |

`web4j` 定义契约，实现由使用方决定。

---

## 相关文档

- [ARCHITECTURE.md](ARCHITECTURE.md) — 令牌在整体架构中的位置
- [MVC.md](MVC.md) — `Web4jAuthFilter` 如何取出凭证
- [SECURITY.md](SECURITY.md) / [SHIRO.md](SHIRO.md) — 安全框架如何调用 `Web4jAuthenticator`
- [util4j 的 CRYPTO.md](../../util4j/docs/CRYPTO.md) — `TokenUtil` 的同类实现（更轻量，无会话）
