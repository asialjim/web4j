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
package com.asialjim.web4j;


import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * {@code web4j-mvc} 的装配入口。
 *
 * <p>{@link ComponentScan} 不带参数时扫描本类所在的包及其子包，即
 * {@code com.asialjim.web4j}——<b>只扫库自己的组件</b>（advice、configuration、内置 controller），
 * 不涉及使用方的业务包。
 *
 * <p>使用方引入依赖后 {@code @Import} 或在配置类上 {@code @ComponentScan} 到本类即可，
 * 不需要额外指定包名。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Configuration
@ComponentScan
public class Web4jMvc {
}
