package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.sophia.agent.AndroidActionAdapter
import com.example.sophia.data.local.ChatMessageEntity
import com.example.sophia.data.local.SophiaDatabase
import com.example.sophia.data.local.TaskEntity
import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.SophiaTask
import com.example.sophia.model.StepStatus
import com.example.sophia.model.TaskStatus
import com.example.sophia.model.TaskStep
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app_name string matches Sophia AI`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Sophia AI", context.getString(R.string.app_name))
    }

    @Test
    fun `Room database stores and restores chat messages and task step timelines`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SophiaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val task = SophiaTask(
                userGoal = "वाई-फाई सेटिंग्स खोलो",
                steps = listOf(
                    TaskStep(0, "Parse command", "local_command_parser", StepStatus.COMPLETED, "OK"),
                    TaskStep(1, "Open Wi-Fi Settings", "android_intent_settings", StepStatus.COMPLETED, "Launched")
                ),
                currentStepIndex = 1,
                status = TaskStatus.COMPLETED,
                verificationEvidence = "Verified Intent",
                actionType = ActionType.OPEN_WIFI_SETTINGS
            )
            val taskId = db.taskDao().insertTask(TaskEntity.fromDomain(task))
            val savedTasks = db.taskDao().observeAllTasks().first()
            assertEquals(1, savedTasks.size)
            val restored = savedTasks.first().toDomain()
            assertEquals(taskId, restored.id)
            assertEquals(2, restored.steps.size)
            assertEquals(TaskStatus.COMPLETED, restored.status)

            db.chatMessageDao().insertMessage(
                ChatMessageEntity(
                    isUser = true,
                    text = "वाई-फाई सेटिंग्स खोलो",
                    timestamp = 1000L,
                    languageCode = AppLanguage.HINDI.code,
                    linkedTaskId = taskId,
                    isVoiceInput = true
                )
            )
            val messages = db.chatMessageDao().observeAllMessages().first()
            assertEquals(1, messages.size)
            assertTrue(messages.first().isVoiceInput)
        } finally {
            db.close()
        }
    }

    @Test
    fun `AndroidActionAdapter reads local time and device telemetry safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val adapter = AndroidActionAdapter(context)

        val timeResult = adapter.execute(ActionType.READ_TIME_DATE, "", AppLanguage.HINDI)
        assertTrue(timeResult.verified)
        assertTrue(timeResult.message.isNotBlank())

        val deviceResult = adapter.execute(ActionType.READ_DEVICE_STATUS, "", AppLanguage.ENGLISH)
        assertTrue(deviceResult.verified)
        assertTrue(deviceResult.message.contains("Android"))
    }
}
