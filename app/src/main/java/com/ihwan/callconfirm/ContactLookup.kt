package com.ihwan.callconfirm

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract

/** 연락처 권한이 있으면 전화번호로 상대 이름을 찾아 줍니다. */
object ContactLookup {

    fun displayName(context: Context, number: String): String? {
        if (number.isEmpty()) return null
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        queryName(context, number)?.let { return it }
        val alt = localNumber(number)
        if (alt != null && alt != number) {
            queryName(context, alt)?.let { return it }
        }
        return null
    }

    private fun queryName(context: Context, number: String): String? {
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            val cursor = context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )
            cursor?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)
                    if (!name.isNullOrBlank()) {
                        return name
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    /** +821012345678 → 01012345678 */
    private fun localNumber(number: String): String? {
        if (number.startsWith("+82")) {
            val rest = number.substring(3)
            if (rest.isNotEmpty()) return "0$rest"
        }
        return null
    }
}
