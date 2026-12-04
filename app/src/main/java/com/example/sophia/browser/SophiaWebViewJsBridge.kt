package com.example.sophia.browser

import android.net.Uri
import com.example.sophia.model.BrowserFormFieldInfo
import com.example.sophia.model.BrowserInteractiveElement
import com.example.sophia.model.InspectedPageContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Safe WebView DOM inspection, sanitization, and non-destructive automation helpers.
 * Zero @JavascriptInterface is exposed to untrusted webpages; all inspection runs via
 * explicit Kotlin evaluateJavascript() calls only when requested.
 */
object SophiaWebViewJsBridge {

    private val BLOCKED_SCHEMES = setOf("javascript", "file", "content", "data", "intent", "vbscript", "about")
    private val SENSITIVE_SUBMIT_KEYWORDS = listOf(
        "pay", "checkout", "purchase", "buy now", "order", "transfer", "send money",
        "delete", "remove account", "deactivate", "confirm payment", "upi", "card",
        "submit", "भुगतान", "पेमेंट", "खरीदें", "डिलीट"
    )

    /**
     * Validates a typed URL or search query for the Built-in WebView Browser.
     * Returns null if a dangerous scheme (javascript:, file:, content:, data:) is given.
     */
    fun sanitizeBrowserUrlOrSearch(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"

        val lower = trimmed.lowercase()
        val colonIdx = lower.indexOf(':')
        if (colonIdx > 0) {
            val scheme = lower.substring(0, colonIdx).trim()
            if (scheme in BLOCKED_SCHEMES) {
                return null
            }
            if (scheme == "http" || scheme == "https") {
                val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
                return if (parsed.host.isNullOrBlank()) null else trimmed
            }
        }

        // Domain-like string without spaces (e.g. "wikipedia.org" or "news.ycombinator.com/top")
        val looksLikeDomain = !trimmed.contains(' ') &&
            Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$").matches(trimmed)
        if (looksLikeDomain) {
            return "https://$trimmed"
        }

        // Otherwise treat as Google search query
        return "https://www.google.com/search?q=${Uri.encode(trimmed)}"
    }

    fun isSafeHttpUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    }

    val INSPECT_PAGE_JS: String = """
        (function() {
            try {
                var sensitiveRegex = /(pay|checkout|purchase|buy\s*now|transfer|upi|credit\s*card|debit\s*card|cvv|delete\s*account|भुगतान|पेमेंट)/i;
                var otpRegex = /(otp|one[\s-]*time|verification\s*code|pin|2fa|two[\s-]*factor|ओटीपी)/i;
                var headings = [];
                var hNodes = document.querySelectorAll('h1, h2, h3');
                for (var i = 0; i < hNodes.length && headings.length < 10; i++) {
                    var ht = (hNodes[i].innerText || '').replace(/\s+/g, ' ').trim();
                    if (ht && headings.indexOf(ht) === -1) headings.push(ht.substring(0, 140));
                }

                var rawBody = (document.body && document.body.innerText) ? document.body.innerText : '';
                var cleanSummary = rawBody.replace(/\s+/g, ' ').trim().substring(0, 2600);

                var interactiveItems = [];
                var clickables = document.querySelectorAll('a[href], button, [role="button"], input[type="button"], input[type="submit"]');
                var tagIdx = 0;
                for (var j = 0; j < clickables.length && interactiveItems.length < 25; j++) {
                    var el = clickables[j];
                    var rect = el.getBoundingClientRect();
                    if (rect.width <= 0 || rect.height <= 0) continue;
                    var label = (el.innerText || el.value || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                    if (!label) continue;
                    tagIdx++;
                    el.setAttribute('data-sophia-idx', String(tagIdx));
                    var tagName = (el.tagName || '').toLowerCase();
                    var typeAttr = (el.getAttribute('type') || '').toLowerCase();
                    var isSens = typeAttr === 'submit' || sensitiveRegex.test(label);
                    interactiveItems.push({
                        index: tagIdx,
                        tag: tagName,
                        text: label.substring(0, 100),
                        href: (el.getAttribute('href') || '').substring(0, 220),
                        isSensitiveSubmit: isSens
                    });
                }

                var formFields = [];
                var hasPassword = false;
                var hasOtp = false;
                var inputs = document.querySelectorAll('input, textarea, select');
                for (var k = 0; k < inputs.length && formFields.length < 20; k++) {
                    var inp = inputs[k];
                    var itype = (inp.getAttribute('type') || inp.tagName || 'text').toLowerCase();
                    if (itype === 'hidden' || itype === 'submit' || itype === 'button') continue;
                    var iname = inp.getAttribute('name') || inp.getAttribute('id') || ('field_' + k);
                    var placeholder = inp.getAttribute('placeholder') || inp.getAttribute('aria-label') || '';
                    var labelText = placeholder;
                    if (!labelText && inp.id) {
                        var lblEl = document.querySelector('label[for="' + inp.id.replace(/"/g, '') + '"]');
                        if (lblEl) labelText = (lblEl.innerText || '').trim();
                    }
                    if (!labelText) labelText = iname;
                    var isPwd = (itype === 'password');
                    var isOtpField = otpRegex.test(iname + ' ' + labelText);
                    if (isPwd) hasPassword = true;
                    if (isOtpField) hasOtp = true;
                    var sens = isPwd || isOtpField || sensitiveRegex.test(iname + ' ' + labelText);
                    var val = sens ? '' : String(inp.value || '').substring(0, 40);
                    formFields.push({
                        name: String(iname).substring(0, 60),
                        inputType: itype.substring(0, 30),
                        label: String(labelText).replace(/\s+/g, ' ').trim().substring(0, 80),
                        valuePreview: val,
                        required: Boolean(inp.required),
                        isSensitive: sens
                    });
                }

                var hasCaptcha = Boolean(
                    document.querySelector('[class*="captcha" i], [id*="captcha" i], iframe[src*="recaptcha"], iframe[src*="hcaptcha"], iframe[src*="turnstile"]')
                ) || /\b(i am not a robot|verify you are human|captcha)\b/i.test(cleanSummary);

                var hasPayment = sensitiveRegex.test(cleanSummary.substring(0, 900)) &&
                    Boolean(document.querySelector('input[autocomplete*="cc-"], input[name*="card" i], input[name*="upi" i]'));

                return JSON.stringify({
                    url: String(window.location.href || ''),
                    title: String(document.title || ''),
                    headings: headings,
                    summaryText: cleanSummary,
                    interactiveItems: interactiveItems,
                    formFields: formFields,
                    hasPasswordField: hasPassword,
                    hasOtpField: hasOtp,
                    hasCaptcha: hasCaptcha,
                    hasPaymentKeyword: hasPayment
                });
            } catch (err) {
                return JSON.stringify({ error: String(err && err.message ? err.message : err) });
            }
        })();
    """.trimIndent()

    val SCROLL_DOWN_JS: String = "(function(){ window.scrollBy({top: Math.round(window.innerHeight * 0.72), behavior: 'smooth'}); return 'OK'; })();"
    val SCROLL_UP_JS: String = "(function(){ window.scrollBy({top: -Math.round(window.innerHeight * 0.72), behavior: 'smooth'}); return 'OK'; })();"

    fun buildClickElementJs(targetQuery: String): String {
        val quoted = JSONObject.quote(targetQuery.trim())
        return """
            (function() {
                var target = $quoted.toLowerCase();
                var sensitiveRegex = /(pay|checkout|purchase|buy\s*now|transfer|upi|delete\s*account|confirm\s*order|भुगतान|पेमेंट|खरीदें)/i;
                var candidates = document.querySelectorAll('[data-sophia-idx], a[href], button, [role="button"]');
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var idx = (el.getAttribute('data-sophia-idx') || '').toLowerCase();
                    var label = (el.innerText || el.value || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                    if (!label && !idx) continue;
                    if (idx === target || label.toLowerCase() === target || (target.length >= 2 && label.toLowerCase().indexOf(target) !== -1)) {
                        var t = (el.getAttribute('type') || '').toLowerCase();
                        if (t === 'submit' || sensitiveRegex.test(label)) {
                            return 'BLOCKED_SENSITIVE:' + label.substring(0, 80);
                        }
                        el.scrollIntoView({behavior: 'smooth', block: 'center'});
                        el.click();
                        return 'CLICKED:' + label.substring(0, 80);
                    }
                }
                return 'NOT_FOUND';
            })();
        """.trimIndent()
    }

    /**
     * Fills non-password, non-OTP, non-payment fields for form preview.
     * NEVER triggers form.submit() or clicks any submit button.
     */
    fun buildFillFieldsJs(fieldMap: Map<String, String>): String {
        val jsonPayload = JSONObject()
        fieldMap.forEach { (k, v) -> jsonPayload.put(k.trim().lowercase(), v) }
        val payloadLiteral = jsonPayload.toString()
        return """
            (function() {
                var values = $payloadLiteral;
                var sensitiveRegex = /(password|passcode|otp|pin|cvv|card|upi|bank|pan|aadhaar)/i;
                var filled = [];
                var skippedSensitive = [];
                var missing = [];
                var inputs = document.querySelectorAll('input, textarea');
                for (var i = 0; i < inputs.length; i++) {
                    var el = inputs[i];
                    var itype = (el.getAttribute('type') || el.tagName || 'text').toLowerCase();
                    if (itype === 'hidden' || itype === 'submit' || itype === 'button') continue;
                    var keys = [
                        (el.getAttribute('name') || ''),
                        (el.getAttribute('id') || ''),
                        (el.getAttribute('placeholder') || ''),
                        (el.getAttribute('aria-label') || '')
                    ];
                    var joined = keys.join(' ').toLowerCase();
                    if (itype === 'password' || sensitiveRegex.test(joined)) {
                        skippedSensitive.push(keys[0] || keys[2] || 'sensitive_field');
                        continue;
                    }
                    var matchedVal = null;
                    for (var keyName in values) {
                        if (!Object.prototype.hasOwnProperty.call(values, keyName)) continue;
                        if (joined.indexOf(keyName) !== -1) {
                            matchedVal = values[keyName];
                            break;
                        }
                    }
                    if (matchedVal !== null) {
                        el.value = String(matchedVal);
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        filled.push({ field: (keys[0] || keys[2] || ('field_' + i)), valuePreview: String(matchedVal).substring(0, 40), filled: true });
                    } else if (el.required && !el.value) {
                        missing.push(keys[0] || keys[2] || ('required_' + i));
                    }
                }
                return JSON.stringify({ filled: filled, skippedSensitive: skippedSensitive, missing: missing });
            })();
        """.trimIndent()
    }

    /**
     * Parses raw string returned by WebView.evaluateJavascript into InspectedPageContext.
     */
    fun parseInspectedPageJson(tabId: String, rawEvalResult: String?): InspectedPageContext? {
        val unwrapped = unwrapEvaluateJsString(rawEvalResult) ?: return null
        return runCatching {
            val obj = JSONObject(unwrapped)
            if (obj.has("error") && !obj.has("url")) return null

            val headings = mutableListOf<String>()
            val hArr = obj.optJSONArray("headings") ?: JSONArray()
            for (i in 0 until hArr.length()) {
                val h = hArr.optString(i).trim()
                if (h.isNotBlank()) headings.add(h)
            }

            val items = mutableListOf<BrowserInteractiveElement>()
            val iArr = obj.optJSONArray("interactiveItems") ?: JSONArray()
            for (i in 0 until iArr.length()) {
                val item = iArr.optJSONObject(i) ?: continue
                items.add(
                    BrowserInteractiveElement(
                        index = item.optInt("index", i + 1),
                        tag = item.optString("tag", "button"),
                        text = item.optString("text", ""),
                        href = item.optString("href", ""),
                        isSensitiveSubmit = item.optBoolean("isSensitiveSubmit", false)
                    )
                )
            }

            val fields = mutableListOf<BrowserFormFieldInfo>()
            val fArr = obj.optJSONArray("formFields") ?: JSONArray()
            for (i in 0 until fArr.length()) {
                val f = fArr.optJSONObject(i) ?: continue
                fields.add(
                    BrowserFormFieldInfo(
                        name = f.optString("name", "field_$i"),
                        inputType = f.optString("inputType", "text"),
                        label = f.optString("label", ""),
                        valuePreview = f.optString("valuePreview", ""),
                        required = f.optBoolean("required", false),
                        isSensitive = f.optBoolean("isSensitive", false)
                    )
                )
            }

            val url = obj.optString("url", "")
            val title = obj.optString("title", "")
            val summaryText = obj.optString("summaryText", "")

            val hasPaymentKeyword = obj.optBoolean("hasPaymentKeyword", false) ||
                SENSITIVE_SUBMIT_KEYWORDS.any { kw ->
                    kw in listOf("checkout", "confirm payment", "upi", "card") &&
                        title.lowercase().contains(kw)
                }

            InspectedPageContext(
                tabId = tabId,
                url = url,
                title = title,
                headings = headings,
                summaryText = summaryText,
                interactiveItems = items,
                formFields = fields,
                hasPasswordField = obj.optBoolean("hasPasswordField", false),
                hasOtpField = obj.optBoolean("hasOtpField", false),
                hasCaptcha = obj.optBoolean("hasCaptcha", false),
                hasPaymentKeyword = hasPaymentKeyword,
                inspectedAtMs = System.currentTimeMillis()
            )
        }.getOrNull()
    }

    fun unwrapEvaluateJsString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val trimmed = raw.trim()
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length >= 2) {
            return runCatching { JSONObject("{\"v\":$trimmed}").getString("v") }.getOrNull()
        }
        return trimmed
    }
}
