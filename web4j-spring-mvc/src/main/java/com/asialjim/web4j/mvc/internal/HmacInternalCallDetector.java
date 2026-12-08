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
package com.asialjim.web4j.mvc.internal;

import com.asialjim.util4j.crypto.HmacUtil;
import com.asialjim.util4j.crypto.TokenUtil;
import com.asialjim.web4j.internal.InternalCallContext;
import com.asialjim.web4j.internal.InternalCallDetector;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.Objects;
import java.util.Optional;

/**
 * 基于 HMAC 的内部调用判定。
 *
 * <p>两道独立校验，任一不过即判定为外部调用：
 * <ol>
 *   <li><b>凭证合法</b>：{@code x-internal-key} 是服务端用共享密钥签发的短期令牌，
 *       含服务名与签发时间。签名不对、已过期、格式不对都算失败。</li>
 *   <li><b>请求未被篡改</b>：{@code x-internal-sig} 覆盖「凭证 + 方法 + 路径」。
 *       只有凭证合法还不够——攻击者截获一个合法请求后可以把路径从
 *       {@code /api/user/1001} 改成 {@code /api/user/1002} 再重放，签名把它挡住。</li>
 * </ol>
 *
 * <p><b>为什么不在签名里再带一个时间戳</b>：凭证本身已经带签发时间并由
 * {@link TokenUtil#verify} 校验窗口，凭证有效期内签名才可能通过，重复带时间戳
 * 只是多一个字段要同步。
 *
 * <p>两道都失败时只记 debug——外部请求本来就不带这些头，逐条 warn 会刷满日志。
 * 只有"带了头但没通过"才值得 warn，那是真实的入侵信号。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class HmacInternalCallDetector implements InternalCallDetector {

    /**
     * 签名用的分隔符。
     *
     * <p>用 {@code \n} 而不是 {@code |}：路径里可能含 {@code |}（虽然罕见），
     * 但不可能含换行。分隔符一旦被数据污染，签名覆盖的边界就会歧义。
     */
    private static final String SEPARATOR = "\n";

    private final byte[] secret;
    private final long maxAgeSeconds;

    /**
     * @param secret        共享密钥，至少 16 字节
     * @param maxAgeSeconds 凭证最大有效期（秒）
     */
    public HmacInternalCallDetector(byte[] secret, long maxAgeSeconds) {
        this.secret = Objects.requireNonNull(secret, "secret 不能为空");
        if (secret.length < 16)
            throw new IllegalArgumentException("密钥至少 16 字节（128 bit），实际 " + secret.length + " 字节");
        if (maxAgeSeconds <= 0)
            throw new IllegalArgumentException("maxAgeSeconds 必须为正，实际 " + maxAgeSeconds);
        this.maxAgeSeconds = maxAgeSeconds;
    }

    @Override
    public boolean internal(InternalCallContext context) {
        if (Objects.isNull(context))
            return false;

        if (StringUtils.isAnyBlank(context.key(), context.signature())) {
            if (log.isDebugEnabled())
                log.debug("[web4j-internal]-判定-外部 缺少凭证或签名 path={}", context.path());
            return false;
        }

        // 第一关：凭证是真品且未过期
        Optional<String> service = TokenUtil.verify(this.secret, context.key(), this.maxAgeSeconds);
        if (service.isEmpty()) {
            log.warn("[web4j-internal]-判定-凭证无效 path={} key={}",
                    context.path(), brief(context.key()));
            return false;
        }

        // 第二关：签名绑定 method + path，防止凭证被拿去调用别的接口
        String canonical = context.key() + SEPARATOR + context.method() + SEPARATOR + context.path();
        if (!HmacUtil.verifyBase64(this.secret, canonical, context.signature())) {
            log.warn("[web4j-internal]-判定-签名不匹配 service={} method={} path={}",
                    service.get(), context.method(), context.path());
            return false;
        }

        if (log.isDebugEnabled())
            log.debug("[web4j-internal]-判定-内部 service={} method={} path={}",
                    service.get(), context.method(), context.path());
        return true;
    }

    /**
     * 只保留凭证前 8 个字符用于日志关联，避免把完整凭证写进日志。
     *
     * @param key 凭证
     * @return 截断后的凭证
     */
    private String brief(String key) {
        if (key == null)
            return "null";
        return key.length() <= 8 ? key : key.substring(0, 8) + "...";
    }
}
