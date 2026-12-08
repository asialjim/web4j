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

import java.time.Duration;
import java.util.Set;

/**
 * 会话存储。
 *
 * <p>凭 {@code sessionId} 存取会话数据。令牌本身不含业务信息，所以每次请求
 * 都要靠这里把"提货单"换成真实数据。
 *
 * <p><b>泛型参数</b>：实际使用中 {@code S} 就是 {@link Web4jSession}。保留泛型是为了
 * 让"需要精简视图"或"已有自己的会话模型"的场景不必继承或包装它。
 *
 * <p><b>存活时间由实现方决定</b>，通过 {@link #ttl()} 暴露出来，而不是让每个方法
 * 都带上一个 {@code Duration} 入参。缓存介质不同、部署形态不同，合适的值也不同——
 * Redis 里可能是 {@code SETEX} 的一个参数，本地实现可能是 {@code ExpiringMap}
 * 的淘汰策略。把它作为入参只会让每个调用点都去重复同一个常量。
 *
 * <p><b>实现要求</b>：
 * <ul>
 *   <li>线程安全</li>
 *   <li>{@link #put}、{@link #putUserSessions(String, Set)} 与 {@link #ttl()} 必须用<b>同一个</b>存活时长，
 *       否则滑动续期会悄悄改变会话寿命</li>
 *   <li>过期的会话在 {@link #get} 时应当返回 {@code null}，
 *       不能返回已过期的数据</li>
 * </ul>
 *
 * <p><b>不要用内存实现上生产</b>：多副本部署下各实例的会话互不可见，
 * 用户会在实例间跳转时随机掉线。生产环境应使用 Redis 之类的集中存储。
 *
 * @param <S> 会话数据类型
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public interface SessionStore<S extends Web4jSession> {

    /**
     * 会话存活时间。
     *
     * <p>暴露出来是为了让上层能在<b>不关心实现细节</b>的前提下知道"这次会话能活多久"——
     * 比如给客户端下发 Cookie 的 {@code Max-Age}，或者判断是否需要提前续期。
     *
     * <p>{@link #put} 必须使用这个值：写入与续期走的是同一个方法，两处不一致时，
     * 会话寿命会随"有没有被访问过"而漂移，配置里写的数字就失去意义了。
     *
     * @return 存活时长
     */
    Duration ttl();

    /**
     * 写入会话。
     *
     * <p>key 取 {@link Web4jSession#getId()}，不单独传参。同一个事实只存一处，
     * 就不会出现"传进来的编号和会话里的 id 不一致"这种编译期发现不了、
     * 运行期极难定位的问题。
     *
     * <p>已存在同一编号时覆盖，存活时间取 {@link #ttl()}。
     *
     * <p>返回传入的 {@code session} 而不是 {@code void}，是为了让实现方可以直接
     * 用 Spring Cache 的注解：{@code @CachePut} 会拿返回值当作缓存内容，
     * 方法返回 {@code void} 时它不知道要存什么。
     *
     * @param session 会话数据，{@code getId()} 不能为空白
     * @return 同一个 {@code session}，便于链式调用与注解驱动
     */
    S put(S session);

    /**
     * 读取会话。
     *
     * <p>返回 {@code S} 而不是 {@code Optional<S>}，同样是为了兼容 Spring Cache 的
     * {@code @Cacheable}——它直接把返回值当作缓存命中结果。不存在或已过期时返回
     * {@code null}，调用方需要自行判空。
     *
     * @param sessionId 会话编号
     * @return 会话数据；不存在或已过期时返回 {@code null}
     */
    S get(String sessionId);

    /**
     * 删除会话（登出）。
     *
     * <p>会话不存在时静默返回——登出是幂等操作。
     *
     * @param sessionId 会话编号
     */
    void remove(String sessionId);

    /**
     * 覆盖某个用户的活跃会话索引。
     *
     * <p><b>语义是直接替换</b>，不是往集合里追加：传进来的集合会成为新的完整索引，
     * 之前的内容全部丢弃。调用方需要"加一个"或"删一个"时，先 {@link #getUserSessions}
     * 取出、改完再整体写回。
     *
     * <p>之所以不做成"追加/移除单个"，是为了让接口在 Redis、数据库、本地 Map 上
     * 都能用同样的语义实现——增量操作在不同存储上的原子性差别很大，与其在不支持的
     * 实现上退化成"读改写"，不如统一交给调用方。
     *
     * <p>索引条目与普通会话共用 {@link #ttl()}，所以它可能比某些会话先过期。
     * 反查时应当把已失效的编号剔除，见 {@link #getUserSessions}。
     *
     * @param userid     用户编号
     * @param sessionIds 该用户的全部活跃会话编号，会整体替换旧值
     * @return 写入的集合
     */
    Set<String> putUserSessions(String userid, Set<String> sessionIds);

    /**
     * 查询某个用户的活跃会话索引。
     *
     * <p>返回 {@code null} 表示该用户没有索引条目（从未登录，或索引已过期）；
     * 返回空集合表示有索引但里面没有编号。调用方两种都要处理。
     *
     * <p>返回的集合<b>可能包含已失效的编号</b>——索引与会话各自过期，中间会有一段
     * 不一致的窗口。使用前建议逐个 {@link #get} 校验，或直接删掉取不到的那些。
     *
     * @param userid 用户编号
     * @return 会话编号集合；无索引条目时为 {@code null}
     */
    Set<String> getUserSessions(String userid);

    /**
     * 删除某个用户的整个会话索引。
     *
     * <p>用于"踢掉该用户全部会话"或清理场景。只想移除单个会话时，应当
     * {@link #getUserSessions} 取出、移除、再 {@link #putUserSessions} 写回——
     * 本方法会把所有会话编号一起抹掉。
     *
     * @param userid 用户编号
     */
    void removeUserSessions(String userid);
}
