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
package com.asialjim.web4j.client.adapter;

/**
 * 阻塞式实现的类型标记。
 *
 * <p>本身没有任何方法——它存在的意义是让扫描器能区分"这个环境用阻塞客户端"
 * 和"这个环境用响应式客户端"，从而选出正确的实现类。
 *
 * <p>用抽象类而不是接口：实现方通常还要继承别的东西，或者需要共享一段
 * 构建逻辑（比如统一加拦截器）。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public abstract class RestClientHttpExchangeAdapterFactory implements HttpExchangeAdapterFactory {
}
