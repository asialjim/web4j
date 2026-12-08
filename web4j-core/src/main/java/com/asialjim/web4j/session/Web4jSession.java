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
package com.asialjim.web4j.session;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 登录会话。
 *
 * <p>字段按来源分三组：
 * <ul>
 *   <li><b>会话自身</b>：编号、访问串号、访问令牌、CSRF 令牌</li>
 *   <li><b>本系统用户</b>：用户编号、所属应用编号</li>
 *   <li><b>渠道侧身份</b>：渠道用户编号/联合编号、渠道令牌、渠道应用与加密参数——
 *       用于回跳渠道接口时带上它那边的凭证</li>
 * </ul>
 *
 * <p>{@code Serializable} 是为了能放进会话存储（Redis、本地 session 等）。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Data
public class Web4jSession implements Serializable {
    @Serial
    private static final long serialVersionUID = 4617201414586691754L;
    /**会话编号*/
    private String id;
    /**访问串号*/
    private String trace;
    /**访问令牌*/
    private String token;
    /**CSRF令牌*/
    private String csrf;
    /**用户编号*/
    private String userid;
    /**所属应用编号*/
    private String appid;
    /**渠道用户授权令牌*/
    private String chlUserCode;
    /**渠道用户编号-openid*/
    private String chlUserid;
    /**渠道用户访问令牌*/
    private String chlSessionKey;
    /**渠道用户联合编号-unionid*/
    private String chlUnionid;
    /**渠道类型*/
    private String chlType;
    /**渠道应用编号*/
    private String chlAppid;

    /**渠道应用用户密钥*/
    private String chlUserEncKey;
    /**渠道应用用户密钥偏移量*/
    private String chlUserEncIv;
    /**渠道应用用户加密类型*/
    private String chlUserEncType;

    /**登陆时间*/
    private LocalDateTime loginTime;

    /**
     * 角色表。
     *
     * <p>只存标识，不存判定逻辑——"这个角色能做什么"是安全框架的事。
     * 安全框架接入时把它展开成 {@code GrantedAuthority} 或 Shiro 的 role。
     *
     * <p>值是<b>登录时的快照</b>。管理员改了用户的角色，要等该用户下次登录
     * （或主动踢下线）才生效。想立刻生效只能每次请求都查库，那会话里存就没意义了。
     */
    private Set<String> roles = new LinkedHashSet<>();

    /**
     * 权限表。
     *
     * <p>与 {@link #roles} 分开的理由：角色是身份标签（{@code ADMIN}、{@code AUDITOR}），
     * 权限是具体动作（{@code order:read}、{@code order:delete}）。有些系统只用一个维度，
     * 但两者语义不同，合成一个字段会让"角色展开成权限"那一步失去落点。
     *
     * <p>同样只在登录时快照。
     */
    private Set<String> permissions = new LinkedHashSet<>();
}
