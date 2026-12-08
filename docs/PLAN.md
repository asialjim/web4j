# web4j 方案规划

> 状态：规划阶段（P0 待实现）· 2026 年 11 月

---

## 一、定位

**`web4j` 是 `standard4j` 的上层：把 `standard4j` 定义的 `Result` / `ResCode` / `BusinessException` 落到 Web 层。**

`standard4j` 已经给了"数据长什么样"（统一响应体、异常体系、校验器），`web4j` 负责"怎么把它接进 Spring"：

```text
HTTP 请求
   │
   ▼
┌──────────────────────────────┐
│ 请求侧：TraceId、入参日志、参数校验 │
├──────────────────────────────┤
│ 业务 Controller               │
├──────────────────────────────┤
│ 响应侧：自动包装成 Result       │  ← web4j 的核心
│        异常 → Result           │
├──────────────────────────────┤
│ 出站侧：声明式 HTTP 客户端      │  ← web4j-client
└──────────────────────────────┘
```

不复刻 `standard4j` 已有的东西：`Result`、`ResCode`、异常体系、校验器全部直接复用。

---

## 二、模块划分

```text
web4j                            父 pom
├── web4j-core                   纯逻辑：包装判定、异常映射、分页归一（不依赖 Spring Web）
├── web4j-mvc                    Servlet 栈适配（Spring MVC）
├── web4j-client                 出站：声明式 HTTP 客户端
└── web4j-spring-boot-starter    自动装配
```

### 为什么有 `web4j-core`

响应包装的判定逻辑（要不要包、包成什么形状）、异常到 `ResCode` 的映射规则、分页参数归一——这些**都不需要 `HttpServletRequest`**。

抽出来之后：

- 能直接单元测试，不用起容器
- 将来做 WebFlux 时只需要写一层薄适配，不用把判定逻辑抄一遍
- 使用者可以只看 core 就理解"它到底会怎么改我的响应"

---

## 三、决策记录

| # | 决策 | 理由 |
|---|---|---|
| D1 | **响应默认全包**，配三套跳过机制 | 见下节 |
| D2 | **WebFlux 放 P2** | `standard4j` / `cache4j` 都是命令式风格，WebFlux 用户群小；先把 MVC 稳定住 |
| D3 | **包名 `com.asialjim.web4j`** | 与 `com.asialjim.standard4j` / `com.asialjim.cache4j` 一致。不沿用参考项目的 `com.asialjim.microapplet.web.mvc`——那是业务项目的命名空间 |
| D4 | **不集成 Feign，改用 `@HttpExchange`** | Spring Framework 6.1 起官方推 `HttpServiceProxyFactory` + `RestClientAdapter` / `WebClientAdapter`，Feign 已不再是官方推荐路径 |
| D5 | **`web4j-client` 要做** | 出站能力与入站是两件事，但同属"Web 层"，放一起更连贯 |
| D6 | **`Long` 序列化为 `String`，默认开启** | 前端 JS 的 `Number` 超过 2^53 会精度丢失；可配置关闭 |
| D7 | **异常响应的 HTTP 状态码按异常类型映射** | 统一 200 会让监控看不到 5xx 率、网关也难以按状态做策略 |
| D8 | **不合并两个注解**：`@HttpExchange.url` 永远是 Spring 原生语义（路径或完整地址），从不被借去当服务名 | 用一个位置存两件事，只能靠 URI 改写拦截器，每个请求一次字符串处理且与 Spring 的拼接顺序耦合 |
| D9 | **扫描入口是 `@HttpExchange`，`@HttpExchangeClient` 是可选标记** | 入口用 Spring 原生注解符合其约定；标记注解表达"这是微服务客户端，要走负载均衡" |
| D10 | **两种形态**：有 `@HttpExchangeClient` = 微服务客户端（负载均衡）；只有 `@HttpExchange` = 纯 HTTP 客户端（直连） | 一个标记区分两条完全不同的装配路径，不需要额外配置项 |
| D11 | **注册用 `setBeanClass(接口)` + `setInstanceSupplier`，不用 `FactoryBean`** | 前者已能让 Spring 知道 bean 类型，`FactoryBean` 是多余的一层 |
| D12 | **SPI 是 `HttpExchangeAdapterFactory.build(@Nullable HttpExchangeClient)`，单参数** | 传注解实例而非 `String`：整个声明交给实现，将来加属性不用改签名；`client == null` 即"纯 HTTP 客户端"。不传 `clientType`：`createClient(aClass)` 会让 Spring 自己读注解，绝对 URI 时裸 `RestClient` 就够 |

---

## 四、响应包装（核心能力）

### 默认全包

业务方法返回业务对象，框架自动包成 `Result<T>`：

```java
@GetMapping("/user/{id}")
public User find(@PathVariable Long id) { ... }

// 实际响应：
// {"code":"0","message":"success","data":{...}}
```

返回 `Result` 本身时**不重复包装**；返回 `void` / `ResponseEntity` / `String`（视图名）等特殊类型时按规则跳过。

### 三套跳过机制

| 机制 | 粒度 | 用途 |
|---|---|---|
| `@RwIgnore` | 方法 / 类 | 显式声明"这个接口不要包" |
| URI 白名单 | 配置项 | 第三方回调、健康检查、静态资源等成片跳过 |
| 返回类型判定 | 自动 | `Result` 不再包；`ResponseEntity` / `void` / 文件流跳过 |

**为什么三套都要**：

- 注解适合**单个接口**的例外（"这个接口要给第三方裸 JSON"）
- 白名单适合**成片的**例外（`/actuator/**`、`/callback/**`）
- 类型判定是**兜底**，避免把已经包好的 `Result` 再包一层

参考项目里 `@ResultWrap`（显式启用）与 `@RwIgnore`（显式忽略）并存，语义重叠、容易困惑。本方案只保留 `@RwIgnore`——**默认全包**的前提下，"启用"这个注解没有意义。

---

## 五、分级与范围

### P0 — 最小可用

| 能力 | 说明 |
|---|---|
| **响应包装** | core 判定 + mvc 适配 |
| **全局异常处理** | `BusinessException` / `SystemException` / `@Valid` 校验失败 / Spring 内置异常 → `Result` |
| **Jackson 配置** | 时间格式、`Long` → `String`（防前端精度丢失）、null 策略 |
| **分页参数** | 基于 `standard4j.result.PageMeta`，不另造分页模型 |
| **自动装配** | starter + `spring.factories` / `AutoConfiguration.imports` |

### P1 — 日常必需

| 能力 | 说明 |
|---|---|
| 请求日志 | 入参、出参、耗时；敏感字段走 `standard4j.sensitive` 掩码 |
| TraceId | 请求头透传 + MDC，供日志串联 |
| 参数校验集成 | `standard4j.validate` 的校验器接到 `@Valid` |
| 跨域 / 编码 | 基础 Web 配置 |

### P2 — 按需

| 能力 | 说明 |
|---|---|
| `web4j-flux` | Reactive 栈适配，复用 core |
| WebFlux 版 client | `WebClientAdapter` |

### 独立模块

| 能力 | 说明 |
|---|---|
| `web4j-client` | 声明式 HTTP 客户端，见下节 |

---

## 六、出站：声明式 HTTP 客户端

用 Spring 官方路径替代 Feign：

```java
@HttpExchange(url = "/api/user", contentType = "application/json")
public interface UserApi {

    @GetExchange("/{id}")
    Result<User> find(@PathVariable Long id);
}
```

注册：

```java
@Bean
UserApi userApi(RestClient.Builder builder) {
    RestClient client = builder.baseUrl("http://user-service").build();
    return HttpServiceProxyFactory
            .builderFor(RestClientAdapter.create(client))
            .build()
            .createClient(UserApi.class);
}
```

`web4j-client` 在官方能力之上加三件事：

1. **自动注册**：`@EnableHttpExchangeClients` 扫描指定包下的 `@HttpExchange` 接口
2. **统一拦截**：透传 TraceId、租户 ID 等请求头；`Result` 的 `code != 0` 转成 `BusinessException`
3. **服务地址解析**：由 `@HttpExchangeClient` 注解指定（见下）

### 全自动注册

**使用者不需要写任何 `@Bean`。** 一个注解扫包装：

```java
@Configuration
@EnableHttpExchangeClients("com.example.api")
public class ClientConfig { }
```

**扫描入口是 `@HttpExchange`** —— 这是 Spring 原生的 HTTP 接口注解，用它当入口符合 Spring 自己的约定，也意味着"凡是被 Spring 认作 HTTP 客户端的接口都会被扫到"。

```text
@EnableHttpExchangeClients
   |  @Import
   v
EnableHttpExchangeClientsRegistrar              ImportBeanDefinitionRegistrar
   |  扫包，条件 = @HttpExchange
   v
逐个接口判定
   |
   +-- 同时有 @HttpExchangeClient  -->  微服务客户端（走负载均衡）
   |
   +-- 只有 @HttpExchange          -->  纯 HTTP 客户端（直连）
   |
   v
GenericBeanDefinition
   setBeanClass(接口本身)
   setLazyInit(true)
   setInstanceSupplier(() -> 建代理)
```

### 两种客户端形态

#### ① 微服务客户端：`@HttpExchange` + `@HttpExchangeClient`

```java
@HttpExchangeClient("user-service")
@HttpExchange("/api/user")
public interface UserApi {

    @GetExchange("/{id}")
    Result<User> find(@PathVariable Long id);
}
```

- `@HttpExchangeClient.value()` = **服务名**
- `@HttpExchange.url` = **接口级路径前缀**（相对路径，不是服务名）
- 注册时用**带负载均衡**的 adapter 工厂
- 等价于 Feign 客户端的定位：服务发现 + 负载均衡 + 拦截器

#### ② 纯 HTTP 客户端：只有 `@HttpExchange`

```java
@HttpExchange(url = "http://localhost:9001/api/user")
public interface LocalUserApi {

    @GetExchange("/{id}")
    Result<User> find(@PathVariable Long id);
}
```

- `url` 是**完整地址**（带 URI scheme）
- 不需要服务名，不需要负载均衡
- 注册时用**直连**的 adapter 工厂
- 语义就是"调一个固定的第三方接口"

#### 判定规则

```text
接口上有 @HttpExchangeClient ？
  ├─ 是  →  微服务客户端
  │         必须能从 @HttpExchangeClient.value() 解析出服务名
  │         @HttpExchange.url 必须是相对路径（以 / 开头或不以 scheme 开头）
  │
  └─ 否  →  纯 HTTP 客户端
            必须能从 @HttpExchange.url 取到完整地址（带 URI scheme）
            取不到 → 启动失败
```

**两边都判错的情况**：既没有 `@HttpExchangeClient`，`@HttpExchange.url` 又只是相对路径 `/api/user`——这个接口没有服务来源，注册了也调不通。**启动时直接失败**，不注册。

### 为什么这个分工是干净的

| | 微服务客户端 | 纯 HTTP 客户端 |
|---|---|---|
| `@HttpExchange.url` | 路径前缀（`/api/user`）| 完整地址（`http://host:8080/api/user`）|
| `@HttpExchangeClient` | 有，给服务名 | 无 |
| 走负载均衡 | 是 | 否 |
| 服务来源 | 注册中心 / 静态映射 | 注解里写死 |

**`url` 的语义始终是 Spring 原生语义**——它永远是路径或地址，从不被我们"借"去当服务名。这是不合并两个注解换来的最大好处：**没有隐含约定**。

### 为什么用 `setBeanClass` + `setInstanceSupplier`，不用 `FactoryBean`

```java
GenericBeanDefinition bd = new GenericBeanDefinition();
bd.setBeanClass(aClass);           // 声明类型 = 接口本身
bd.setLazyInit(true);              // 用到时才创建
bd.setInstanceSupplier(() -> ...); // 延迟到实例化时才建代理
```

`setBeanClass(接口)` 让 Spring 知道"这个 bean 的类型是 `UserApi`"，`@Autowired UserApi` 能按类型注入；`setInstanceSupplier` 把真正的代理创建推迟到第一次取用。两件事各有现成机制，`FactoryBean` 是多余的一层。

### 核心 SPI：`HttpExchangeAdapterFactory`

```java
public interface HttpExchangeAdapterFactory {

    /**
     * 为一个 HTTP 客户端接口建适配器。
     *
     * @param client {@code @HttpExchangeClient} 实例；
     *               <b>为 {@code null} 表示纯 HTTP 客户端</b>（接口上只有 {@code @HttpExchange}）
     * @return Spring 原生的 {@code HttpExchangeAdapter}
     */
    HttpExchangeAdapter build(@Nullable HttpExchangeClient client);
}
```

**只有这一个参数。** 之前我加过 `Class<?> clientType`，用于让纯 HTTP 客户端的实现方去读 `@HttpExchange.url`——那是多余的，理由见下。

**为什么传注解实例而不是 `String`**：

`String target` 只能表达"一个字符串"，等于把注解的语义在 SPI 边界上拍扁了。传实例则是把**整个声明**交给实现，将来 `@HttpExchangeClient` 增加属性（超时、重试次数、鉴权类型），SPI 签名不用动。

**`null` 的语义是明确的**："这个接口不是微服务客户端"。注解在不在，本身就是那个信号，不需要额外的布尔参数或枚举。

**返回 `HttpExchangeAdapter` 而不是地址字符串**：`HttpExchangeAdapter` 是 Spring 原生接口（`RestClientAdapter` / `WebClientAdapter` 都实现它），携带的是**一整套可用的客户端配置**：baseUrl、拦截器链、超时、序列化。如果 SPI 只返回一个地址，拦截器还得另找地方配。

### 为什么 `clientType` 是多余的

代理是这样创建的：

```java
HttpServiceProxyFactory factory = HttpServiceProxyFactory.builderFor(adapter).build();
return factory.createClient(aClass);
```

`createClient(aClass)` 拿到的 `aClass` **本身就是那个接口**，`HttpServiceProxyFactory` 会自己从接口上读 `@HttpExchange` / `@GetExchange` 等注解，把 `url` 解析成请求 URI。

关键在于：**`@HttpExchange.url` 是绝对 URI 时，Spring 直接就用它，不要求 `RestClient` 有 baseUrl**。

```java
@HttpExchange(url = "http://localhost:9001/api/user")
public interface LocalUserApi { ... }
```

配一个**没设 baseUrl 的裸 `RestClient`** 就够了：

```java
RestClient restClient = RestClient.builder().build();
return RestClientAdapter.create(restClient);
```

请求路径由 `aClass` 上的注解提供，SPI 这边什么都不用知道。所以纯 HTTP 客户端的实现里**一行注解读取都不需要**。

### 两个实现

| 实现 | 用于 | 实现 |
|---|---|---|
| `LoadBalancedAdapterFactory` | 微服务客户端（`client != null`）| 从 `client.value()` 取服务名 |
| `DirectAdapterFactory` | 纯 HTTP 客户端（`client == null`）| 只建一个裸 `RestClient` |

```java
// LoadBalancedAdapterFactory
@Override
public HttpExchangeAdapter build(@Nullable HttpExchangeClient client) {
    Assert.notNull(client, "微服务客户端必须声明 @HttpExchangeClient");
    RestClient restClient = loadBalancedBuilder
            .baseUrl("http://" + client.value())     // 服务名当主机名
            .build();
    return RestClientAdapter.create(restClient);
}

// DirectAdapterFactory
@Override
public HttpExchangeAdapter build(@Nullable HttpExchangeClient client) {
    RestClient restClient = directBuilder.build();   // 不设 baseUrl
    return RestClientAdapter.create(restClient);
}
```

**注册时怎么选工厂**：判断接口上有无 `@HttpExchangeClient`，注入对应的工厂 bean。两条路各自只做一件事，互不干扰。

### 服务发现不需要自己实现

```java
RestClient restClient = loadBalancedRestClientBuilder
        .baseUrl("http://" + serviceName)      // 服务名直接当主机名
        .build();
return RestClientAdapter.create(restClient);
```

`@LoadBalanced` 的拦截器会在发请求时把 `user-service` 解析成真实实例。**`web4j` 只提供 SPI，接不接、怎么接由使用方决定。**

### `@HttpExchangeClient.value()` 可以是三种东西

由 `HttpExchangeAdapterFactory` 的实现决定怎么解释：

| 写法 | 实现可以做 |
|---|---|
| `@HttpExchangeClient("user-service")` | 服务发现 |
| `@HttpExchangeClient("${user.service.name}")` | 先解析占位符，再当服务名 |
| `@HttpExchangeClient("http://10.0.1.5:8080")` | 直接当 baseUrl，不走负载均衡 |

**占位符解析放在框架侧**（`Environment.resolvePlaceholders`，Spring 现成的能力、与实现无关）。**解析结果怎么用放在 SPI 侧**——因为它依赖接入的是注册中心还是静态配置。

### 解析失败就让启动失败

不猜、不兜底、不默认连 localhost。后者在生产上表现为"调用超时"，排查成本远高于启动失败。

失败信息要具体到能直接改：

```text
无法注册 HTTP 客户端 com.example.api.UserApi：
  接口只有 @HttpExchange("/api/user")，既没有 @HttpExchangeClient 提供微服务名，
  也没有给出完整地址。
  请二选一：
    @HttpExchangeClient("user-service")  + @HttpExchange("/api/user")
    @HttpExchange("http://host:8080/api/user")
```

### 日志里记录什么

拦截器同时记录**服务标识原值**和**解析后地址**：

```text
[web4j-client]-调用-形态=微服务 服务=user-service 地址=http://10.0.1.5:8080 path=/api/user/1001
[web4j-client]-调用-形态=直连   地址=http://localhost:9001 path=/api/user/1001
```

只记解析后的地址，日志里就看不出"在调哪个服务"。两个都记才有排查价值。

**不做的东西**：负载均衡、熔断、重试、服务注册——这些是 Spring Cloud LoadBalancer / Resilience4j / Nacos 的职责。`web4j` 只提供一个 SPI 让它们接进来。

---

## 七、不做什么

明确排除，避免范围膨胀：

| 不做 | 理由 |
|---|---|
| **Feign 集成** | Spring 6.1 起官方路径是 `@HttpExchange`，Feign 已不是推荐方向（D4）|
| **重新定义 `Result` / `ResCode`** | `standard4j` 已有，重复定义会让使用者面对两套模型 |
| **重新实现校验器** | 同上，`standard4j.validate` 有 8 个 |
| **负载均衡 / 熔断 / 限流** | 属于 Spring Cloud / Resilience4j，不在 Web 层职责内 |
| **ORM / 数据访问** | 不属于 Web 层 |
| **自建序列化** | 用 Jackson，只做配置 |
| **`standard4j` 之外的基础工具** | 那是 `util4j` 的职责 |

---

## 八、推进顺序

```text
1. web4j-core      包装判定 + 异常映射 + 分页归一（纯逻辑，可单测）
2. web4j-mvc       薄适配层：Filter / ResponseBodyAdvice / ControllerAdvice
3. web4j-spring-boot-starter   自动装配
4. demo 模块       真实调用验证（含跳过机制的三个用例）
5. web4j-client    声明式客户端
6. web4j-flux      P2
```

每一步都能独立编译、独立测试，不存在"做了一半跑不起来"的阶段。

---

## 九、异常与 HTTP 状态码映射

按决策 D7，异常类型决定 HTTP 状态码，**不再统一 200**。

| 异常来源 | 状态码 | `Result.code` |
|---|---|---|
| `BusinessException`（`standard4j`）| **422** Unprocessable Entity | 取自异常自带的 `ResCode` |
| `SystemException`（`standard4j`）| **500** Internal Server Error | 同上 |
| `@Valid` / `BindException` / `MethodArgumentNotValidException` | **400** | 参数校验失败码 |
| `MissingServletRequestParameterException` | **400** | 缺少必填参数 |
| `MethodArgumentTypeMismatchException` | **400** | 参数类型不匹配 |
| `HttpMessageNotReadableException` | **400** | 请求体不可解析 |
| `HttpRequestMethodNotSupportedException` | **405** | 方法不支持 |
| `HttpMediaTypeNotSupportedException` | **415** | 媒体类型不支持 |
| `NoHandlerFoundException` | **404** | 路径不存在 |
| 认证 / 授权（由各项目自己的安全框架抛） | **401 / 403** | 透传 |
| 其它未识别异常 | **500** | 系统错误码 |

### 为什么业务异常用 422 而不是 400

`400 Bad Request` 的语义是"你的请求我读不懂"——参数缺失、格式错、JSON 解析失败。

而 `BusinessException` 的场景通常是"请求我完全读懂了，但业务规则不允许"：余额不足、状态不匹配、库存不够。这类错误用 `422 Unprocessable Entity` 更准确，也让前端能把"表单填错"和"业务被拒"分开处理。

如果觉得 422 太窄，退一步用 400 也行——但**不要用 200**：那会让所有"业务失败"在监控上和"成功"长得一样，5xx 率、错误率全部失真。

### 与前端约定的两条线

```text
HTTP 状态码  →  网关 / 监控 / 告警 关心
Result.code  →  业务代码关心细分的错误原因
```

两者都要有，缺一不可。只给状态码，前端拿不到"余额不足"和"库存不足"的区别；只给 code，网关和监控看不出有没有出错。

---

## 十、待定

| # | 问题 | 当前倾向 |
|---|---|---|
| Q4 | `web4j-client` 是否也做 `WebClient`（响应式）版本 | 先只做 `RestClient`；等 `web4j-flux` 时一起 |
| Q5 | URI 白名单的配置粒度 | 前缀匹配即可；是否支持正则待使用中验证 |
| Q6 | 请求日志默认级别 | `debug`（与 `cache4j` 一致，不用 `info`）|
