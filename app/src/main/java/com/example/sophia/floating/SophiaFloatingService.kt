package com.example.sophia.floating

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.sophia.agent.SophiaAgentEngine
import com.example.sophia.model.AvatarAnimationState
import com.example.sophia.model.VoiceState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Module 3: Real Floating Sophia Popup Service.
 * Uses WindowManager (TYPE_APPLICATION_OVERLAY) + Android 14–16 foregroundServiceType="specialUse".
 * Shares SophiaAgentEngine so voice, Gemini AI brain, TTS, and task memory stay completely unified.
 */
class SophiaFloatingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null

    private lateinit var windowManager: WindowManager
    private lateinit var engine: SophiaAgentEngine

    private var bubbleView: FrameLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleRingView: View? = null
    private var bubbleImageView: ImageView? = null
    private var pulseAnimator: ObjectAnimator? = null

    private var expandedView: LinearLayout? = null
    private var expandedParams: WindowManager.LayoutParams? = null
    private var expandedAvatarView: ImageView? = null
    private var expandedStatusText: TextView? = null
    private var expandedReplyText: TextView? = null
    private var expandedMicButton: Button? = null
    private var expandedStopButton: Button? = null
    private var isExpanded = false

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        engine = SophiaAgentEngine.getInstance(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopFloatingServiceCleanly()
            return START_NOT_STICKY
        }

        ensureNotificationChannel()
        val notification = buildForegroundNotification()
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)

        if (!Settings.canDrawOverlays(this)) {
            engine.setFloatingServiceRunning(false)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (bubbleView == null) {
            attachBubbleOverlay()
        }
        engine.setFloatingServiceRunning(true)

        if (collectorJob == null) {
            collectorJob = serviceScope.launch {
                engine.snapshot.collect { snap ->
                    val browserStatus = if (snap.browserWorkflow.isActive) {
                        "🌐 ${snap.browserWorkflow.progressPercent}% • ${snap.browserWorkflow.currentStep.ifBlank { snap.browserWorkflow.stageLabel }}"
                    } else ""
                    val standbyTag = if (snap.settings.voiceStandby) "Standby • " else ""
                    val modeTag = "[${snap.settings.operatingMode.name}] "
                    updateOverlaysFromSnapshot(
                        avatarState = snap.avatarState,
                        voiceState = snap.voiceStatus.state,
                        statusMsg = snap.voiceStatus.partialTranscript.ifBlank {
                            browserStatus.ifBlank {
                                snap.voiceStatus.statusMessage.ifBlank {
                                    "$standbyTag$modeTag${snap.avatarState.localizedLabel(snap.settings.language)}"
                                }
                            }
                        },
                        replyPreview = snap.latestReplyPreview
                    )
                }
            }
        }
        return START_STICKY
    }

    private fun attachBubbleOverlay() {
        val bubbleSizePx = dp(70)
        val imageSizePx = dp(58)

        val container = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }

        val ring = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2A9B87F5"))
                setStroke(dp(2), Color.parseColor("#9B87F5"))
            }
        }
        container.addView(ring, FrameLayout.LayoutParams(bubbleSizePx, bubbleSizePx, Gravity.CENTER))
        bubbleRingView = ring

        val avatarImage = ImageView(this).apply {
            setImageResource(R.drawable.img_sophia_avatar_idle_1796300045299)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            contentDescription = getString(R.string.cd_sophia_orb)
        }
        container.addView(avatarImage, FrameLayout.LayoutParams(imageSizePx, imageSizePx, Gravity.CENTER))
        bubbleImageView = avatarImage

        val params = WindowManager.LayoutParams(
            bubbleSizePx,
            bubbleSizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20)
            y = dp(220)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var dragging = false

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).roundToInt()
                    val dy = (event.rawY - downRawY).roundToInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        dragging = true
                    }
                    if (dragging) {
                        params.x = startX + dx
                        params.y = startY + dy
                        windowManager.updateViewLayout(container, params)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        toggleExpandedPanel()
                    }
                    true
                }

                else -> false
            }
        }

        windowManager.addView(container, params)
        bubbleView = container
        bubbleParams = params

        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.94f, 1.08f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.94f, 1.08f)
        ).apply {
            duration = 1400L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    private fun toggleExpandedPanel() {
        if (isExpanded) {
            detachExpandedPanel()
        } else {
            attachExpandedPanel()
        }
    }

    private fun attachExpandedPanel() {
        if (expandedView != null) return

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.parseColor("#F4101220"))
                setStroke(dp(1), Color.parseColor("#9B87F5"))
            }
        }

        // Top Header: Avatar + Title + Minimize & Close
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val avatar = ImageView(this).apply {
            setImageResource(R.drawable.img_sophia_avatar_idle_1796300045299)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }
        expandedAvatarView = avatar
        header.addView(avatar, LinearLayout.LayoutParams(dp(44), dp(44)))

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(8), 0)
        }
        val titleTv = TextView(this).apply {
            text = "Sophia AI"
            setTextColor(Color.parseColor("#F3F4FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }
        val statusTv = TextView(this).apply {
            text = "Ready"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        expandedStatusText = statusTv
        titleColumn.addView(titleTv)
        titleColumn.addView(statusTv)
        header.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        val minBtn = createChipButton("Min", "#1E223B", "#B4B9D2") {
            detachExpandedPanel()
        }
        header.addView(minBtn)

        val closeBtn = createChipButton("✕", "#3B151B", "#F87171") {
            serviceScope.launch {
                engine.repository.setFloatingPopupEnabled(false)
                stopFloatingServiceCleanly()
            }
        }.apply {
            (layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(6)
        }
        val closeLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(36)
        ).apply { marginStart = dp(6) }
        header.addView(closeBtn, closeLp)

        panel.addView(header)

        // Reply Preview Box
        val replyBox = TextView(this).apply {
            text = "नमस्ते Sir! बोलिए या कमांड लिखिए..."
            setTextColor(Color.parseColor("#F3F4FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#171A2E"))
            }
        }
        expandedReplyText = replyBox
        panel.addView(
            replyBox,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )

        // Text Command Input + Send
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val commandInput = EditText(this).apply {
            hint = "YouTube kholo / बात करें..."
            setHintTextColor(Color.parseColor("#7F86A8"))
            setTextColor(Color.parseColor("#F3F4FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#1E223B"))
                setStroke(dp(1), Color.parseColor("#2D3354"))
            }
        }
        val sendBtn = createChipButton("Send", "#9B87F5", "#090A12") {
            val text = commandInput.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                commandInput.setText("")
                engine.submitCommand(text, isVoice = false)
            }
        }
        commandInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                val text = commandInput.text?.toString()?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    commandInput.setText("")
                    engine.submitCommand(text, isVoice = false)
                }
                true
            } else {
                false
            }
        }
        inputRow.addView(
            commandInput,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        inputRow.addView(
            sendBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(40)
            ).apply { marginStart = dp(8) }
        )
        panel.addView(
            inputRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )

        // Voice Mic + Stop + Open Full App row
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val micBtn = createChipButton("🎤 बोलें", "#7B61FF", "#FFFFFF") {
            engine.toggleVoiceListening()
        }
        expandedMicButton = micBtn

        val stopBtn = createChipButton("⏹ रोकें", "#1E223B", "#60A5FA") {
            engine.emergencyStopAll()
        }
        expandedStopButton = stopBtn

        val appBtn = createChipButton("ऐप खोलें", "#271F4F", "#E9E2FF") {
            detachExpandedPanel()
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(launchIntent)
        }

        val browserBtn = createChipButton("🌐 Browser", "#1B2E4B", "#93C5FD") {
            detachExpandedPanel()
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_TAB, "AUTOMATION")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(launchIntent)
        }

        controlsRow.addView(micBtn, LinearLayout.LayoutParams(0, dp(42), 1.1f))
        controlsRow.addView(
            stopBtn,
            LinearLayout.LayoutParams(0, dp(42), 0.9f).apply { marginStart = dp(6) }
        )
        controlsRow.addView(
            browserBtn,
            LinearLayout.LayoutParams(0, dp(42), 1.1f).apply { marginStart = dp(6) }
        )
        controlsRow.addView(
            appBtn,
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(6) }
        )
        panel.addView(
            controlsRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )

        val panelWidth = (resources.displayMetrics.widthPixels * 0.88f).roundToInt().coerceAtMost(dp(350))
        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(100)
        }

        windowManager.addView(panel, params)
        expandedView = panel
        expandedParams = params
        isExpanded = true

        val snap = engine.snapshot.value
        val browserStatus = if (snap.browserWorkflow.isActive) {
            "🌐 ${snap.browserWorkflow.progressPercent}% • ${snap.browserWorkflow.currentStep.ifBlank { snap.browserWorkflow.stageLabel }}"
        } else ""
        val standbyTag = if (snap.settings.voiceStandby) "Standby • " else ""
        val modeTag = "[${snap.settings.operatingMode.name}] "
        updateOverlaysFromSnapshot(
            avatarState = snap.avatarState,
            voiceState = snap.voiceStatus.state,
            statusMsg = browserStatus.ifBlank {
                "$standbyTag$modeTag${snap.avatarState.localizedLabel(snap.settings.language)}"
            },
            replyPreview = snap.latestReplyPreview
        )
    }

    private fun detachExpandedPanel() {
        expandedView?.let {
            runCatching { windowManager.removeView(it) }
        }
        expandedView = null
        expandedParams = null
        expandedAvatarView = null
        expandedStatusText = null
        expandedReplyText = null
        expandedMicButton = null
        expandedStopButton = null
        isExpanded = false
    }

    private fun updateOverlaysFromSnapshot(
        avatarState: AvatarAnimationState,
        voiceState: VoiceState,
        statusMsg: String,
        replyPreview: String
    ) {
        val portraitRes = when (avatarState) {
            AvatarAnimationState.WORKING,
            AvatarAnimationState.SEARCHING -> R.drawable.img_sophia_avatar_laptop_1796300038453

            AvatarAnimationState.GREETING,
            AvatarAnimationState.GOODBYE,
            AvatarAnimationState.SUCCESS -> R.drawable.img_sophia_avatar_wave_1796300035544

            else -> R.drawable.img_sophia_avatar_idle_1796300045299
        }
        val ringColor = when (avatarState) {
            AvatarAnimationState.LISTENING -> "#38BDF8"
            AvatarAnimationState.SPEAKING -> "#9B87F5"
            AvatarAnimationState.THINKING -> "#FBBF24"
            AvatarAnimationState.ERROR -> "#F87171"
            AvatarAnimationState.SUCCESS, AvatarAnimationState.GREETING -> "#34D399"
            else -> "#60A5FA"
        }

        bubbleImageView?.setImageResource(portraitRes)
        (bubbleRingView?.background as? GradientDrawable)?.setStroke(dp(2), Color.parseColor(ringColor))

        expandedAvatarView?.setImageResource(portraitRes)
        expandedStatusText?.text = statusMsg
        if (replyPreview.isNotBlank()) {
            expandedReplyText?.text = replyPreview
        }
        expandedMicButton?.text = if (voiceState == VoiceState.LISTENING) "⏹ सुनना रोकें" else "🎤 बोलें"
    }

    private fun createChipButton(
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.parseColor(fgHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), 0, dp(10), 0)
            minHeight = dp(36)
            minimumHeight = dp(36)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor(bgHex))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun stopFloatingServiceCleanly() {
        collectorJob?.cancel()
        collectorJob = null
        pulseAnimator?.cancel()
        detachExpandedPanel()
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
        engine.setFloatingServiceRunning(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        pulseAnimator?.cancel()
        detachExpandedPanel()
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
        engine.setFloatingServiceRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating Sophia Assistant",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active while the user-enabled Floating Sophia Popup bubble is on screen."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SophiaFloatingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Sophia AI Floating Assistant Active")
            .setContentText("Tap Sophia bubble anywhere on screen to talk or give commands.")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "Stop Floating", stopPending)
            .build()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val EXTRA_OPEN_TAB = "sophia_open_tab"
        private const val CHANNEL_ID = "sophia_floating_channel"
        private const val NOTIFICATION_ID = 2026
        private const val ACTION_STOP = "com.example.sophia.floating.STOP"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, SophiaFloatingService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SophiaFloatingService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
