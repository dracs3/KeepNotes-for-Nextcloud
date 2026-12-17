package com.keepnc.data.remote

/**
 * Non-successful HTTP status from a call made directly with OkHttp (e.g. Login Flow v2),
 * so callers can react to specific codes such as 403.
 */
class HttpStatusException(
    val code: Int,
    message: String
) : IllegalStateException(message)
