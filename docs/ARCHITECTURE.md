# web4j 架构

## 定位

`web4j` 解决**Web 层的横切关注点**：响应格式、异常映射、会话令牌、服务间调用。它不管业务逻辑，也不管安全框架选型。

判断某个东西该不该进 `web4j`：

> 它是否是**每个 Web 项目都要做、且做法应该一致**的事？是 → 进。

## 技术选型

| 决策 | 选择 | 理由 |
|---|---|---|
| 响应体 | 复用 `standard4j` 的 `Result<T>` | 全工作区统一，前端一套解析 |
| 异常体系 | 复用 `standard4j` 的 `ResCode` | 错误码与 HTTP 状态已绑定 |
| 安全框架 | **不绑定**，三套适配 | Spring Security / Shiro / 都不用 |
| 会话存储 | **只给契约** | 存 Redis / 库 / 内存是部署决策 |
| 令牌 | HMAC 签名的自包含凭证 | 无状态，水平扩容无需共享 |
| 客户端 | 接口 + 注解，运行期生成实现 | 类型安全，地址配置化 |
| HTTP 客户端 | `RestClient` / `WebClient` 双适配 | 同步/异步各取所需 |

## 模块分层

```text
┌───────────────────────────────────────────────────────────────┐
│  starter 层（自动配置，三选一）                                  │
│  web4j-spring-mvc-starter                                     │
│  web4j-spring-security-starter    web4j-spring-shiro-starter  │
├───────────────────────────────────────────────────────────────┤
│  适配层                                                        │
│  web4j-spring-mvc        web4j-spring-security                │
│  web4j-spring-client     web4j-spring-shiro                   │
│  ├─ client-restclient                                         │
│  └─ client-webclient                                          │
├───────────────────────────────────────────────────────────────┤
│  核心层（无 Spring 依赖）                                       │
│  web4j-core                                                   │
│  异常映射 · SessionStore 契约 · 令牌工具 · PageQuery            │
└───────────────────────────────────────────────────────────────┘
```

**`web4j-core` 不依赖 Spring。** 它的 22 个类只依赖 JDK 和 `standard4j`。

## 为什么 core 要独立

三个现实理由：

1. **`SessionStore` 契约要被多种实现复用**——Redis 实现可能需要单独发布
2. **令牌工具（`SessionTokenUtil`）可以在非 Web 环境用**——比如定时任务需要验证令牌
3. **异常映射体系（`ExceptionMapper`）不依赖 MVC**——`ThrowMapper` 可以在任何捕获异常的地方用

如果全部塞进 `web4j-spring-mvc`，上面三种场景都得引一堆 Spring Web 依赖。

## 三条能力线

### 线一：响应包装与异常映射

```text
Controller 返回裸对象
    │
    ▼  ResponseAdvice（ResponseBodyAdvice）
    │  ① 有 @IgnoreWrapResult？跳过
    │  ② 返回值已是 Result？跳过
    │  ③ Content-Type 不适配？跳过
    ▼
Result.ok(data)

Controller 抛异常
    │
    ▼  ExceptionAdvice（@ExceptionHandler(Throwable)）
    │  ThrowMapper 按类型分派：
    │    BusinessException   → 其 ResCode
    │    SystemException     → 其 ResCode
    │    Error              → 单独处理
    │    VirtualMachineError → 不吞
    │    其它               → 500 不泄露
    ▼
Result.fail(...)
```

两个 Advice 都不涉及安全框架——纯 Spring MVC。

### 线二：会话令牌

```text
登录
    │
    ▼  业务代码验证凭证（密码 / 验证码 / OAuth）
    │
    ▼  Web4jAuthenticator.create(session)
    │  ├─ SessionStore.put(session)          存会话数据
    │  ├─ SessionTokenUtil.issue(secret, id)  签发令牌
    │  └─ 生成 CSRF 令牌
    ▼
返回 { token, csrf }

后续请求
    │
    ▼  Web4jAuthFilter / Security Filter / Shiro Filter
    │  ① 从 header 取 token
    │  ② verifyToken(secret, token, maxAge)   验签 + 检查时效
    │  ③ sessionStore.get(sessionId)          加载会话
    │  ④ 放进上下文（RequestContext / SecurityContext / Subject）
    ▼
业务代码拿会话
```

**令牌是自包含的**：`sessionId` 编码在令牌里，服务端只存 session 数据。所以不用存"令牌 → sessionId"的映射表。

### 线三：服务间内部调用

```text
服务 A 调服务 B
    │
    ▼  声明式客户端（@MicroServiceClient）
    │  InternalCallSigner 计算 HMAC
    │  ├─ 签名内容：method + path + timestamp + body
    │  └─ 写进请求头（InternalCallHeaders）
    ▼
服务 B 收到请求
    │
    ▼  HmacInternalCallDetector
    │  ① 请求头里有签名？没有 → 不是内部调用
    │  ② 验签 + 检查时间窗
    │  ③ 通过 → 标记为内部调用，设置 InternalCallContext
    ▼
内部接口放行
```

**为什么内部调用要单独签名**：

- 用户令牌代表"某个用户"，内部调用代表"某个服务"
- 内部接口可能不需要用户身份，但需要确认"这是可信服务发来的"
- 即使内部接口意外暴露在公网，没有签名也调不通

## 依赖关系

```text
                    standard4j（Result / ResCode / PageMeta）
                        ↑
                    web4j-core
                        ↑
    ┌───────────────────┼───────────────────┐
    │                   │                   │
web4j-spring-mvc   web4j-spring-security  web4j-spring-shiro
    │                   │                   │
    ├───────────────────┴───────────────────┤
    │                                       │
web4j-spring-client                  （各自 starter）
    ├── client-restclient
    └── client-webclient
```

注意 `web4j-spring-mvc` 是三个安全适配层的共同基础——它提供"从请求取凭证"和"响应包装"。

## 核心抽象

### `ExceptionMapper` 体系

```text
ThrowMapper                    分派器，判断异常归谁处理
├── ExceptionMapper            受检异常
├── ErrorMapper                Error
├── BusinessExceptionMapper    standard4j 的 BusinessException
├── SystemExceptionMapper      standard4j 的 SystemException
├── RuntimeExceptionMapper     其它运行时异常
├── IOExceptionMapper          IO 异常
├── VirtualMachineErrorMapper  OOM / StackOverflow（特殊处理）
└── ThrowableMapper            兜底

ExceptionMapping<T>(int status, Result<T> result)     映射结果
ExceptionMappingResolver                              解析器
```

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

后三个方法支持"踢掉某用户的全部会话"——改密码、封号时需要。

### `Web4jSession`

```java
public class Web4jSession implements Serializable {
    private String id;              // 会话 ID
    private String trace;           // 链路追踪
    private String token;           // 令牌
    private String csrf;            // CSRF 令牌
    private String userid;
    private String appid;
    private String chlUserCode;     // 渠道用户编码
    private String chlUserid;
    private String chlSessionKey;   // 渠道会话密钥（如微信 session_key）
    private String chlUnionid;
    // ...
}
```

`chl*` 字段是为第三方渠道（微信、支付宝等）预留的——不同渠道有各自的用户标识体系。

## 与其它项目的关系

```text
standard4j    Result / ResCode / PageMeta / PageQuery 的基础
    ↑
web4j         使用上面的类型，不修改它们
    ↑
demo4j        三个应用演示 MVC / Security / Shiro
```

`web4j` 不依赖 `sensitive4j` 或 `cache4j`。会话存储如果要缓存，由使用方自己接。

## 配置总览

```yaml
web4j:
  security:
    session:
      secret: <至少 16 字节>
      max-age-seconds: 1800
      token-key: x-web4j-token        # 从哪个 header 取令牌
      csrf-key: x-web4j-csrf
      source: HEADER                  # 或 COOKIE
      permit-all:                     # 免认证路径
        - /public/**
    internal:
      secret: <内部调用签名密钥>
      max-age-seconds: 30
    access:
      # 访问控制相关配置
```

`internal.max-age-seconds` 默认 30 秒——内部调用的签名时效很短，因为它是机器对机器的调用，不需要人工操作的时间窗。
