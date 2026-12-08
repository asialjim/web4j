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
package com.asialjim.web4j.internal;

/**
 * 内部调用判定的输入。
 *
 * <p>只带判定需要的最小信息：凭证、签名、以及被签名覆盖的方法与路径。
 *
 * <p><b>刻意不携带 {@code HttpServletRequest}</b>：判定逻辑应该能脱离容器单元测试，
 * 也不该给实现方留"从别处读一个可伪造的头"的口子。要扩展判定条件，改这个 record，
 * 让新增字段都是调用方显式传进来的。
 *
 * @param method    请求方法，如 {@code GET}
 * @param path      请求路径（不含查询串）
 * @param key       内部调用凭证，可能为 {@code null}
 * @param signature 请求签名，可能为 {@code null}
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public record InternalCallContext(String method, String path, String key, String signature) {
}
