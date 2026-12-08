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
package com.asialjim.web4j.shiro;

import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authc.SimpleAuthenticationInfo;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.authz.SimpleAuthorizationInfo;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.subject.PrincipalCollection;

import java.util.Optional;
import java.util.Set;

/**
 * 把 web4j 的会话认证接成 Shiro 的 Realm。
 *
 * <p><b>只实现 Realm，不接管 Filter 链。</b>Shiro 的 {@code AbstractShiroFilter}
 * 已经在链上，Realm 是它的数据源——认证走到 {@link #doGetAuthenticationInfo}，
 * 授权走到 {@link #doGetAuthorizationInfo}。使用方继续用自己的
 * {@code shiroFilterFactoryBean} 配路径规则。
 *
 * <p>与 Spring Security 适配的差别：那边要提供一个 {@code OncePerRequestFilter}，
 * 这边不需要——Shiro 的 Realm 就是标准的扩展点。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AllArgsConstructor
public class Web4jShiroRealm extends AuthorizingRealm {

    private final Web4jAuthenticator authenticator;

    /**
     * 只处理 {@link Web4jShiroToken}。
     *
     * <p>不覆盖这个方法的话，Shiro 会把所有令牌都往这个 Realm 送，
     * 使用方如果还有用户名密码登录的 Realm，两者的令牌会互相报类型转换错误。
     *
     * @param token 待判定的令牌
     * @return 是否由本 Realm 处理
     */
    @Override
    public boolean supports(AuthenticationToken token) {
        return token instanceof Web4jShiroToken;
    }

    /**
     * 认证：凭证 → 会话。
     *
     * @param token Shiro 令牌
     * @return 认证信息
     * @throws AuthenticationException 认证失败
     */
    @Override
    protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) throws AuthenticationException {

        Web4jShiroToken shiroToken = (Web4jShiroToken) token;

        Web4jSession session = this.authenticator.authenticate(shiroToken.sessionToken(), shiroToken.verifyCsrf());

        if (log.isDebugEnabled())
            log.debug("[web4j-shiro]-认证-成功 userid={}", session.getUserid());

        return new SimpleAuthenticationInfo(session, shiroToken.getCredentials(), getName());
    }

    /**
     * 授权：从会话里取角色与权限。
     *
     * <p>只读会话里已有的快照，不再查库——查库会让"会话承载权限"这个设计失去意义，
     * 而且 Shiro 默认会缓存授权信息，结果更难预期。
     *
     * @param principals 主体
     * @return 授权信息
     */
    @Override
    protected AuthorizationInfo doGetAuthorizationInfo(PrincipalCollection principals) {
        Web4jSession session = (Web4jSession) principals.getPrimaryPrincipal();

        SimpleAuthorizationInfo info = new SimpleAuthorizationInfo(Optional.ofNullable(session.getRoles()).orElseGet(Set::of));
        info.setStringPermissions(Optional.ofNullable(session.getPermissions()).orElseGet(Set::of));

        if (log.isDebugEnabled())
            log.debug("[web4j-shiro]-授权-加载 userid={} 角色数={} 权限数={}",
                    session.getUserid(), info.getRoles().size(), info.getStringPermissions().size());

        return info;
    }
}
