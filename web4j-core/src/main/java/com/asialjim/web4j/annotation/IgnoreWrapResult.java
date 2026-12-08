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
package com.asialjim.web4j.annotation;

import java.lang.annotation.*;

/**
 * 声明该接口的返回值<b>不要</b>被包装成 {@code Result}。
 *
 * <p>默认策略是全包。这个注解用于单个接口的例外，例如要给第三方回调返回裸 JSON、
 * 或者要自己控制响应体形状。
 *
 * <p>成片的例外请用 URI 白名单（{@code web4j.response.skip-uri-prefixes}），
 * 而不是给一堆方法逐个标注解。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface IgnoreWrapResult {
}
