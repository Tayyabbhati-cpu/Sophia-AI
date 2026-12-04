package com.example.sophia.gmail

import com.example.sophia.model.GmailOtpNotice
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Minimal read-only Gmail REST client (`gmail.readonly` scope only).
 * Fetches recent verification / OTP email snippets strictly on user command,
 * surfaces ephemeral OTP notices in-memory, and NEVER writes OTPs to DB or logs.
 */
class SophiaGmailClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchRecentOtpNotices(
        accessToken: String,
        query: String = "(OTP OR verification OR code) newer_than:2d",
        maxMessages: Int = 4
    ): Result<List<GmailOtpNotice>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Gmail read-only access token is missing."))
        }
        runCatching {
            val encodedQ = URLEncoder.encode(query, "UTF-8")
            val listUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=$maxMessages&q=$encodedQ"
            val listReq = Request.Builder()
                .url(listUrl)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            val messageIds = mutableListOf<String>()
            httpClient.newCall(listReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val code = resp.code
                    if (code == 401 || code == 403) {
                        throw SecurityException("Gmail authorization expired or declined (HTTP $code). Please reconnect Gmail in Settings.")
                    }
                    throw IllegalStateException("Gmail search failed (HTTP $code).")
                }
                val arr = JSONObject(raw).optJSONArray("messages")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val id = arr.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isNotBlank()) messageIds.add(id)
                    }
                }
            }

            val notices = mutableListOf<GmailOtpNotice>()
            for (msgId in messageIds.take(maxMessages)) {
                val msgUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/$msgId" +
                    "?format=metadata&metadataHeaders=From&metadataHeaders=Subject"
                val msgReq = Request.Builder()
                    .url(msgUrl)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                httpClient.newCall(msgReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val raw = resp.body?.string().orEmpty()
                    val obj = JSONObject(raw)
                    val snippet = obj.optString("snippet", "").trim()
                    val payload = obj.optJSONObject("payload")
                    val headersArr = payload?.optJSONArray("headers")
                    var sender = ""
                    var subject = ""
                    if (headersArr != null) {
                        for (h in 0 until headersArr.length()) {
                            val hdr = headersArr.optJSONObject(h) ?: continue
                            when (hdr.optString("name")) {
                                "From" -> sender = hdr.optString("value", "")
                                "Subject" -> subject = hdr.optString("value", "")
                            }
                        }
                    }
                    val detectedOtp = extractOtpFromText("$subject $snippet")
                    if (detectedOtp != null || notices.isEmpty()) {
                        notices.add(
                            GmailOtpNotice(
                                sender = sender.ifBlank { "Sender" },
                                subject = subject.ifBlank { "Verification Email" },
                                otpCode = detectedOtp,
                                snippet = snippet.take(180)
                            )
                        )
                    }
                }
            }
            notices
        }
    }

    companion object {
        private val CONTEXTUAL_OTP_REGEX = Regex(
            "(?:otp|code|pin|passcode|verification|verify|कोड|ओटीपी)\\D{0,22}(\\d{4,8})\\b",
            RegexOption.IGNORE_CASE
        )
        private val TRAILING_CONTEXT_OTP_REGEX = Regex(
            "\\b(\\d{4,8})\\s+(?:is\\s+your|is\\s+the)\\s+(?:(?:otp|verification|security|login|one[-\\s]?time|temporary|pass)\\s+){0,3}(?:code|otp|pin|passcode)\\b",
            RegexOption.IGNORE_CASE
        )

        /**
         * Pure function to extract a 4-8 digit OTP/verification code safely from snippet text.
         */
        fun extractOtpFromText(text: String): String? {
            if (text.isBlank()) return null
            TRAILING_CONTEXT_OTP_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { return it }
            CONTEXTUAL_OTP_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { return it }
            return null
        }
    }
}
