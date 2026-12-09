/*
 * Copyright 2014-2026 <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.asialjim.web4j.client.registrar;

import com.asialjim.web4j.client.adapter.HttpExchangeAdapterFactory;
import com.asialjim.web4j.client.adapter.RestClientHttpExchangeAdapterFactory;
import com.asialjim.web4j.client.adapter.WebClientHttpExchangeAdapterFactory;
import com.asialjim.web4j.client.annotation.EnableWeb4jClients;
import com.asialjim.web4j.client.annotation.MicroServiceClient;
import com.asialjim.web4j.client.internal.InternalCallSigner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.GenericBeanDefinition;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.ResourceLoaderAware;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.invoker.HttpExchangeAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 扫描 {@link HttpExchange} 接口并注册成客户端 Bean。
 *
 * <h2>扫描入口是 {@code @HttpExchange}</h2>
 *
 * <p>Spring 6 的声明式 HTTP 接口本来就以它为准。用同一个入口意味着"用了
 * {@code @HttpExchange} 就能被扫到"，不需要额外标记；是否走负载均衡由接口上
 * 有没有 {@link MicroServiceClient} 决定。
 *
 * <h2>不生成代理，只注册工厂</h2>
 *
 * <p>这里注册的是<b>一个 lambda</b>，真正创建代理发生在容器启动、Bean 首次被需要时。
 * 到那时 {@link HttpExchangeAdapterFactory} 的实现已经被环境模块注册好了——
 * {@code web4j-spring-client-restclient} 提供阻塞实现，
 * 将来 {@code web4j-spring-client-webclient} 提供响应式实现。
 *
 * <p>选哪个实现靠两个抽象基类的类型：
 * {@link RestClientHttpExchangeAdapterFactory} 还是
 * {@link WebClientHttpExchangeAdapterFactory}。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class Web4jClientRegistrar implements
        org.springframework.context.annotation.ImportBeanDefinitionRegistrar,
        ResourceLoaderAware, ApplicationContextAware, EnvironmentAware {

    private static final Logger log = LoggerFactory.getLogger(Web4jClientRegistrar.class);

    /**
     * 内部调用密钥的配置键，与服务端的 {@code HmacInternalCallDetector} 共用。
     */
    private static final String INTERNAL_SECRET = "web4j.internal.secret";

    /**
     * 是否给微服务客户端附加签名头。
     */
    private static final String INTERNAL_CALL_ENABLED = "web4j.client.internal-call-enabled";

    /**
     * 本服务在内部调用中的标识。
     */
    private static final String CLIENT_SERVICE = "web4j.client.service";

    /**
     * 服务名的兜底来源。
     */
    private static final String APPLICATION_NAME = "spring.application.name";

    /**
     * Bean 角色的基础设施标记值。
     */
    private static final int ROLE_INFRASTRUCTURE = 2;

    private ResourceLoader resourceLoader;

    private ApplicationContext applicationContext;

    private Environment environment;

    @Override
    public void setResourceLoader(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void registerBeanDefinitions(org.springframework.core.type.AnnotationMetadata importingClassMetadata,
                                        BeanDefinitionRegistry registry) {

        Map<String, Object> raw = importingClassMetadata
                .getAnnotationAttributes(EnableWeb4jClients.class.getName());

        String[] basePackages = raw == null
                ? new String[0]
                : (String[]) raw.get("basePackages");

        if (basePackages.length == 0)
            basePackages = new String[]{ClassUtils.getPackageName(importingClassMetadata.getClassName())};

        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.setResourceLoader(this.resourceLoader);
        scanner.addIncludeFilter(new AnnotationTypeFilter(HttpExchange.class));

        Set<String> registered = new LinkedHashSet<>();
        for (String basePackage : basePackages)
            for (BeanDefinition candidate : scanner.findCandidateComponents(basePackage))
                register(candidate, registry, registered);
    }

    /**
     * 注册单个客户端。
     *
     * @param candidate  扫描到的定义
     * @param registry   Bean 注册表
     * @param registered 已注册的类型名，避免多个包重叠时重复注册
     */
    private void register(BeanDefinition candidate,
                          BeanDefinitionRegistry registry,
                          Set<String> registered) {

        String beanClassName = candidate.getBeanClassName();
        if (beanClassName == null)
            return;

        if (!registered.add(beanClassName)) {
            if (log.isDebugEnabled())
                log.debug("[web4j-client]-注册-跳过重复的客户端 {}", beanClassName);
            return;
        }

        GenericBeanDefinition definition = new GenericBeanDefinition();
        definition.setBeanClassName(beanClassName);
        definition.setLazyInit(true);
        definition.setRole(ROLE_INFRASTRUCTURE);
        definition.setInstanceSupplier(() -> createClient(beanClassName));

        registry.registerBeanDefinition(beanClassName, definition);

        if (log.isDebugEnabled())
            log.debug("[web4j-client]-注册-客户端 {}", beanClassName);
    }

    /**
     * 创建代理。
     *
     * @param className 接口全类名
     * @return 代理
     */
    private Object createClient(String className) {
        Class<?> type = loadClass(className);

        MicroServiceClient microService = type.getAnnotation(MicroServiceClient.class);
        HttpExchange exchange = type.getAnnotation(HttpExchange.class);

        HttpExchangeAdapterFactory factory = adapterFactory();
        HttpExchangeAdapter adapter = factory.build(microService, exchange);

        HttpServiceProxyFactory proxyFactory =
                HttpServiceProxyFactory.builderFor(adapter).build();

        if (log.isDebugEnabled())
            log.debug("[web4j-client]-创建-{} 微服务={} factory={}",
                    type.getSimpleName(),
                    microService == null ? "否" : microService.value(),
                    factory.getClass().getSimpleName());

        if (exchange == null)
            throw new IllegalStateException("接口 " + type.getName() + " 缺少 @HttpExchange 注解");

        return proxyFactory.createClient(type);
    }

    /**
     * 取当前环境的 adapter 工厂。
     *
     * <p>优先用响应式实现（容器里是 WebFlux 栈时），否则用阻塞实现。
     *
     * @return 工厂
     */
    private HttpExchangeAdapterFactory adapterFactory() {
        Map<String, WebClientHttpExchangeAdapterFactory> reactive =
                this.applicationContext.getBeansOfType(WebClientHttpExchangeAdapterFactory.class);
        if (!reactive.isEmpty())
            return reactive.values().iterator().next();

        Map<String, RestClientHttpExchangeAdapterFactory> blocking =
                this.applicationContext.getBeansOfType(RestClientHttpExchangeAdapterFactory.class);
        if (!blocking.isEmpty())
            return blocking.values().iterator().next();

        throw new IllegalStateException("""
                容器里没有 HttpExchangeAdapterFactory 的实现。
                web4j-spring-client 只提供抽象，需要按运行环境引入实现：
                  - 阻塞栈：web4j-spring-client-restclient
                  - 响应式栈：web4j-spring-client-webclient""");
    }

    /**
     * 内部调用签名器。
     *
     * <p>供环境模块的实现类取用——签名算法只有一份，写在抽象层。
     *
     * <p><b>没有服务名参数</b>：签名里的 subject 是<b>调用方自己</b>的标识，
     * 一个应用只有一个。按被调用方的服务名去查签名器是错的——那样每次调用
     * 都在冒充对方。
     *
     * <p>用静态方法而不是 Bean：环境模块的工厂类可能在很早的阶段构造，
     * 拿不到容器。
     *
     * @param applicationContext 容器
     * @return 签名器；未配置密钥或已关闭时返回 {@code null}
     */
    public static InternalCallSigner signerOf(ApplicationContext applicationContext) {
        Environment env = applicationContext.getEnvironment();

        if (!env.getProperty(INTERNAL_CALL_ENABLED, Boolean.class, Boolean.TRUE))
            return null;

        String secretBase64 = env.getProperty(INTERNAL_SECRET, "");
        if (!StringUtils.hasText(secretBase64))
            return null;

        byte[] secret;
        try {
            secret = Base64.getDecoder().decode(secretBase64);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(INTERNAL_SECRET + " 不是合法的 Base64，请检查配置", e);
        }

        return new InternalCallSigner(secret, resolveServiceName(applicationContext));
    }

    /**
     * 本服务的内部调用标识。
     *
     * <p>优先 {@code web4j.client.service}，其次 {@code spring.application.name}，
     * 都没有就用 {@code unknown}——签名照样有效，只是服务端日志里看不出调用方。
     *
     * @param applicationContext 容器
     * @return 服务标识
     */
    private static String resolveServiceName(ApplicationContext applicationContext) {
        Environment env = applicationContext.getEnvironment();

        String service = env.getProperty(CLIENT_SERVICE);
        if (StringUtils.hasText(service))
            return service;

        return env.getProperty(APPLICATION_NAME, "unknown");
    }

    /**
     * @param className 全类名
     * @return 类
     */
    private static Class<?> loadClass(String className) {
        try {
            return Class.forName(className, false, Thread.currentThread().getContextClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("找不到客户端接口 " + className, e);
        }
    }
}
