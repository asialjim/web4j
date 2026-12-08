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
package com.asialjim.web4j.exception;

import com.asialjim.standard4j.result.Result;

/**
 * 一次异常映射的结果：干净的响应体 + 该用的 HTTP 状态码。
 *
 * @param status 应写入响应的 HTTP 状态码
 * @param result 响应体
 * @param <T>    响应体数据类型
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public record ExceptionMapping<T>(int status, Result<T> result) {
}
