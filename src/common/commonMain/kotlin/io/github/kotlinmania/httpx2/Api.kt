// upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/_api.py
package io.github.kotlinmania.httpx2

fun request(
    method: String,
    url: Any,
    params: Any? = null,
    content: Any? = null,
    data: Any? = null,
    files: Any? = null,
    json: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    auth: Any? = null,
    proxy: Any? = null,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    followRedirects: Boolean = false,
    verify: Any = true,
    trustEnv: Boolean = true,
): Response {
    val client =
        Client(
            cookies = cookies,
            proxy = proxy,
            verify = verify,
            timeout = timeout,
            trustEnv = trustEnv,
        )
    try {
        return client.request(
            method = method,
            url = url,
            content = content,
            data = data,
            files = files,
            json = json,
            params = params,
            headers = headers,
            auth = auth,
            followRedirects = followRedirects,
        )
    } finally {
        client.close()
    }
}

fun get(
    url: Any,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    auth: Any? = null,
    proxy: Any? = null,
    followRedirects: Boolean = false,
    verify: Any = true,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    trustEnv: Boolean = true,
): Response =
    request(
        "GET",
        url,
        params = params,
        headers = headers,
        cookies = cookies,
        auth = auth,
        proxy = proxy,
        followRedirects = followRedirects,
        verify = verify,
        timeout = timeout,
        trustEnv = trustEnv,
    )

fun options(
    url: Any,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    auth: Any? = null,
    proxy: Any? = null,
    followRedirects: Boolean = false,
    verify: Any = true,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    trustEnv: Boolean = true,
): Response =
    request(
        "OPTIONS",
        url,
        params = params,
        headers = headers,
        cookies = cookies,
        auth = auth,
        proxy = proxy,
        followRedirects = followRedirects,
        verify = verify,
        timeout = timeout,
        trustEnv = trustEnv,
    )

fun head(
    url: Any,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    auth: Any? = null,
    proxy: Any? = null,
    followRedirects: Boolean = false,
    verify: Any = true,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    trustEnv: Boolean = true,
): Response =
    request(
        "HEAD",
        url,
        params = params,
        headers = headers,
        cookies = cookies,
        auth = auth,
        proxy = proxy,
        followRedirects = followRedirects,
        verify = verify,
        timeout = timeout,
        trustEnv = trustEnv,
    )

fun post(
    url: Any,
    content: Any? = null,
    data: Any? = null,
    files: Any? = null,
    json: Any? = null,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    auth: Any? = null,
    proxy: Any? = null,
    followRedirects: Boolean = false,
    verify: Any = true,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    trustEnv: Boolean = true,
): Response =
    request(
        "POST",
        url,
        content = content,
        data = data,
        files = files,
        json = json,
        params = params,
        headers = headers,
        cookies = cookies,
        auth = auth,
        proxy = proxy,
        followRedirects = followRedirects,
        verify = verify,
        timeout = timeout,
        trustEnv = trustEnv,
    )

fun put(
    url: Any,
    content: Any? = null,
    data: Any? = null,
    files: Any? = null,
    json: Any? = null,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    auth: Any? = null,
    proxy: Any? = null,
    followRedirects: Boolean = false,
    verify: Any = true,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    trustEnv: Boolean = true,
): Response =
    request(
        "PUT",
        url,
        content = content,
        data = data,
        files = files,
        json = json,
        params = params,
        headers = headers,
        cookies = cookies,
        auth = auth,
        proxy = proxy,
        followRedirects = followRedirects,
        verify = verify,
        timeout = timeout,
        trustEnv = trustEnv,
    )

fun patch(
    url: Any,
    content: Any? = null,
    data: Any? = null,
    files: Any? = null,
    json: Any? = null,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    auth: Any? = null,
    proxy: Any? = null,
    followRedirects: Boolean = false,
    verify: Any = true,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    trustEnv: Boolean = true,
): Response =
    request(
        "PATCH",
        url,
        content = content,
        data = data,
        files = files,
        json = json,
        params = params,
        headers = headers,
        cookies = cookies,
        auth = auth,
        proxy = proxy,
        followRedirects = followRedirects,
        verify = verify,
        timeout = timeout,
        trustEnv = trustEnv,
    )

fun delete(
    url: Any,
    params: Any? = null,
    headers: Any? = null,
    cookies: Any? = null,
    auth: Any? = null,
    proxy: Any? = null,
    followRedirects: Boolean = false,
    verify: Any = true,
    timeout: Any? = DEFAULT_TIMEOUT_CONFIG,
    trustEnv: Boolean = true,
): Response =
    request(
        "DELETE",
        url,
        params = params,
        headers = headers,
        cookies = cookies,
        auth = auth,
        proxy = proxy,
        followRedirects = followRedirects,
        verify = verify,
        timeout = timeout,
        trustEnv = trustEnv,
    )
