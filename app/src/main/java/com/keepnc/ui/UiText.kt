package com.keepnc.ui

import android.content.Context
import androidx.annotation.StringRes

/** Text for the UI that is either already final or a localized string resource with arguments. */
sealed class UiText {
    data class Raw(val text: String) : UiText()

    data class Resource(@StringRes val resId: Int, val args: List<String> = emptyList()) : UiText()

    fun asString(context: Context): String = when (this) {
        is Raw -> text
        is Resource -> context.getString(resId, *args.toTypedArray())
    }
}
