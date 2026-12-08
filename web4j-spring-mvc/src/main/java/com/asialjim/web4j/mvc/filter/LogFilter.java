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
package com.asialjim.web4j.mvc.filter;

import com.asialjim.standard4j.log.LogCons;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * 日志上下文过滤器：把会话号与链路号放进 {@link MDC}，并回写到响应头。
 *
 * <p>日志格式里带上这两个键之后，一条请求打出的所有日志都能按同一组标识串起来，
 * 排查时不用靠时间戳去猜哪几行属于同一次调用。回写响应头是为了让<b>调用方</b>
 * 也能拿到同一组标识——用户报障时能直接给出 traceId，排查无需靠时间戳大海捞针。
 *
 * <p><b>三个标识的来源与去向</b>：
 * <ul>
 *   <li>{@code x-session-id}：由上游透传，缺失时填 {@code TOURIST}——
 *       它标识"谁"，没有就不该编一个假的</li>
 *   <li>{@code x-trace-id}：优先复用上游传来的值，让跨服务的调用链能串成一条；
 *       缺失时本地生成一个 32 位无连字符的 UUID</li>
 *   <li>{@code x-resp-time}：服务端写出响应的时刻，系统默认时区，
 *       格式 {@code yyyy-MM-dd HH:mm:ss.SSS}——调用方与日志对时间用</li>
 * </ul>
 *
 * <p>顺序取 {@code -100}，排在一众业务过滤器之前，保证后续所有日志都能带上这两个键；
 * 同时也尽量早于任何可能提交响应的环节，让回写的响应头有机会生效。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Component
@Order(-100)
public class LogFilter extends HttpFilter {

    /**
     * 上游未传会话号时填入的占位值。
     */
    private static final String NO_SESSION = "TOURIST";

    /**
     * 响应时刻响应头。
     *
     * <p>刻意不在 {@code LogCons} 里，因为它是"响应头"而不是"日志上下文键"，
     * 也不参与 MDC。等确认这套头在多个库里通用之后再上移。
     */
    private static final String X_RESP_TIME = "x-resp-time";

    /**
     * 响应时刻格式。
     *
     * <p>{@link DateTimeFormatter} 是不可变且线程安全的，提成常量避免每个请求都构造一次。
     */

    private static final DateTimeFormatter RESP_TIME_FORMAT =
            new DateTimeFormatterBuilder()
                    .appendValue(ChronoField.YEAR_OF_ERA,4)
                    .appendLiteral("-")
                    .appendValue(ChronoField.MONTH_OF_YEAR,2)
                    .appendLiteral("-")
                    .appendValue(ChronoField.DAY_OF_MONTH,2)
                    .appendLiteral(" ")
                    .appendValue(ChronoField.HOUR_OF_DAY,2)
                    .appendLiteral(":")
                    .appendValue(ChronoField.MINUTE_OF_HOUR,2)
                    .appendLiteral(':')
                    .appendValue(ChronoField.SECOND_OF_MINUTE,2)
                    .appendLiteral('.')
                    .appendValue(ChronoField.MILLI_OF_SECOND,3)
                    .toFormatter()
                    .localizedBy(Locale.ROOT);

    /**
     * 请求进入时写入 MDC，处理完成后回写响应头并清理 MDC。
     *
     * <p>会话号与链路号在进入 {@code try} 之前就算好，是为了让 {@code finally} 里
     * 也能拿到——响应头必须在这两个值可见的范围内写。
     *
     * <p>回写放在 {@code finally} 而不是 {@code chain.doFilter} 之后，是为了保证
     * <b>异常路径上也会回写</b>：出错时调用方更需要 traceId。
     *
     * @param req   请求
     * @param res   响应
     * @param chain 过滤器链
     * @throws IOException      读写异常
     * @throws ServletException Servlet 异常
     */
    @Override
    protected void doFilter(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws IOException, ServletException {

        String sessionId = Optional.ofNullable(req.getHeader(LogCons.xSessionId))
                .filter(StringUtils::hasText)
                .orElse(NO_SESSION);

        String traceId = Optional.ofNullable(req.getHeader(LogCons.xTraceId))
                .filter(StringUtils::hasText)
                .orElseGet(() -> UUID.randomUUID().toString().replace("-", ""));

        try {
            MDC.put(LogCons.xSessionId, sessionId);
            MDC.put(LogCons.xTraceId, traceId);

            chain.doFilter(req, res);
        } finally {
            exposeHeaders(res, sessionId, traceId);
            MDC.remove(LogCons.xSessionId);
            MDC.remove(LogCons.xTraceId);
        }
    }

    /**
     * 把三个标识回写到响应头。
     *
     * <p>用 {@code setHeader} 而不是 {@code addHeader}：同名头以本过滤器给出的值为准，
     * 避免上游或业务代码重复写入后出现多个值。
     *
     * <p>响应已提交（例如下游调用了 {@code flushBuffer}）时，容器的 {@code setHeader}
     * 是空操作而不是异常，所以这里不需要额外判断——头写不进去，但请求本身不受影响。
     *
     * @param res       响应
     * @param sessionId 会话号
     * @param traceId   链路号
     */
    private void exposeHeaders(HttpServletResponse res, String sessionId, String traceId) {
        res.setHeader(LogCons.xSessionId, sessionId);
        res.setHeader(LogCons.xTraceId, traceId);
        res.setHeader(X_RESP_TIME, LocalDateTime.now().format(RESP_TIME_FORMAT));
    }
}
