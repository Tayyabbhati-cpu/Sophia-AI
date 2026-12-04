package com.example.sophia.data.remote

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val TAG = "FirestoreHistoryRepo"

enum class OperationType {
    CREATE, UPDATE, DELETE, LIST
}

@Keep
@IgnoreExtraProperties
data class AutomationHistoryRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val taskId: String = "",
    val command: String = "",
    val category: String = "ANDROID_ACTION",
    val status: String = "QUEUED",
    val progressPercent: Int = 0,
    val stepsCompleted: Int = 0,
    val totalSteps: Int = 0,
    val startTimeMs: Long = 0L,
    val completionTimeMs: Long? = null,
    val targetUrl: String? = null,
    val finalResultSummary: String? = null,
    val errorSummary: String? = null,
    val sourceUrls: List<String> = emptyList(),
    val stepTitles: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ResearchNoteRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val query: String = "",
    val languageCode: String = "hi",
    val summary: String = "",
    val comparisonSummary: String? = null,
    val sourceUrls: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * User-scoped Firestore persistence repository initialized with the single named database ID
 * from `R.string.firestore_database_id`.
 * Never stores passwords, auth tokens, cookies, or form secrets.
 */
class FirestoreHistoryRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google Sign-In required before accessing Firestore.")

    private fun handleFirestoreError(e: Exception, op: OperationType, path: String) {
        val code = (e as? FirebaseFirestoreException)?.code?.name ?: e.javaClass.simpleName
        Log.e(TAG, "Firestore $op failed at $path ($code): ${e.localizedMessage}", e)
    }

    fun observeAutomationHistory(uid: String?): Flow<Result<List<AutomationHistoryRecord>>> {
        if (uid.isNullOrBlank() || auth.currentUser?.uid != uid) {
            return flowOf(Result.success(emptyList()))
        }
        val path = "users/$uid/automation_tasks"
        return flow {
            emitAll(
                db.collection("users")
                    .document(uid)
                    .collection("automation_tasks")
                    .orderBy("startTimeMs", Query.Direction.DESCENDING)
                    .limit(60)
                    .snapshots()
                    .map { snapshot ->
                        val items = snapshot.documents.mapNotNull { doc -> doc.toAutomationHistoryRecord() }
                        Result.success(items)
                    }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        val ex = fsError ?: (error as? Exception)
                        if (ex != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(ex, OperationType.LIST, path)
                        }
                        emit(Result.failure(ex ?: error))
                    }
            )
        }
    }

    fun observeResearchNotes(uid: String?): Flow<Result<List<ResearchNoteRecord>>> {
        if (uid.isNullOrBlank() || auth.currentUser?.uid != uid) {
            return flowOf(Result.success(emptyList()))
        }
        val path = "users/$uid/research_notes"
        return flow {
            emitAll(
                db.collection("users")
                    .document(uid)
                    .collection("research_notes")
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(40)
                    .snapshots()
                    .map { snapshot ->
                        val items = snapshot.documents.mapNotNull { doc -> doc.toResearchNoteRecord() }
                        Result.success(items)
                    }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        val ex = fsError ?: (error as? Exception)
                        if (ex != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(ex, OperationType.LIST, path)
                        }
                        emit(Result.failure(ex ?: error))
                    }
            )
        }
    }

    suspend fun upsertAutomationTask(record: AutomationHistoryRecord): Result<Unit> {
        val docId = sanitizeDocId(record.taskId)
        var docPath = "users/${auth.currentUser?.uid ?: "signed_out"}/automation_tasks/$docId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users")
                .document(uid)
                .collection("automation_tasks")
                .document(docId)
            docPath = ref.path

            val safeCommand = sanitizeNoSecrets(record.command).take(500).ifBlank { "Sophia Task" }
            val safeCategory = if (record.category in ALLOWED_CATEGORIES) record.category else "ANDROID_ACTION"
            val safeStatus = if (record.status in ALLOWED_STATUSES) record.status else "QUEUED"
            val safeSourceUrls = record.sourceUrls
                .mapNotNull { it.trim().takeIf { u -> u.startsWith("http://") || u.startsWith("https://") } }
                .map { it.take(2048) }
                .take(15)
            val safeStepTitles = record.stepTitles.map { sanitizeNoSecrets(it).take(300) }.take(20)

            val existingSnap = ref.get().await()
            if (!existingSnap.exists()) {
                val createPayload = mapOf<String, Any?>(
                    "userId" to uid,
                    "taskId" to docId,
                    "command" to safeCommand,
                    "category" to safeCategory,
                    "status" to safeStatus,
                    "progressPercent" to record.progressPercent.coerceIn(0, 100),
                    "stepsCompleted" to record.stepsCompleted.coerceIn(0, 50),
                    "totalSteps" to record.totalSteps.coerceIn(0, 50),
                    "startTimeMs" to record.startTimeMs.coerceAtLeast(0L),
                    "completionTimeMs" to record.completionTimeMs?.coerceAtLeast(0L),
                    "targetUrl" to record.targetUrl?.trim()?.take(2048)?.takeIf { it.isNotBlank() },
                    "finalResultSummary" to record.finalResultSummary?.let { sanitizeNoSecrets(it).take(4000) }?.takeIf { it.isNotBlank() },
                    "errorSummary" to record.errorSummary?.let { sanitizeNoSecrets(it).take(1000) }?.takeIf { it.isNotBlank() },
                    "sourceUrls" to safeSourceUrls,
                    "stepTitles" to safeStepTitles,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }

                ref.set(createPayload).await()
            } else {
                val existingStatus = existingSnap.getString("status") ?: ""
                if (existingStatus in TERMINAL_STATUSES) {
                    return Result.success(Unit)
                }
                val updatePayload = mapOf<String, Any?>(
                    "status" to safeStatus,
                    "progressPercent" to record.progressPercent.coerceIn(0, 100),
                    "stepsCompleted" to record.stepsCompleted.coerceIn(0, 50),
                    "totalSteps" to record.totalSteps.coerceIn(0, 50),
                    "completionTimeMs" to record.completionTimeMs?.coerceAtLeast(0L),
                    "targetUrl" to record.targetUrl?.trim()?.take(2048)?.takeIf { it.isNotBlank() },
                    "finalResultSummary" to record.finalResultSummary?.let { sanitizeNoSecrets(it).take(4000) }?.takeIf { it.isNotBlank() },
                    "errorSummary" to record.errorSummary?.let { sanitizeNoSecrets(it).take(1000) }?.takeIf { it.isNotBlank() },
                    "sourceUrls" to safeSourceUrls,
                    "stepTitles" to safeStepTitles,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }

                ref.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveResearchNote(
        query: String,
        languageCode: String,
        summary: String,
        comparisonSummary: String?,
        sourceUrls: List<String>
    ): Result<Unit> {
        val docId = sanitizeDocId("note_${System.currentTimeMillis()}")
        var docPath = "users/${auth.currentUser?.uid ?: "signed_out"}/research_notes/$docId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users")
                .document(uid)
                .collection("research_notes")
                .document(docId)
            docPath = ref.path
            val safeLang = if (languageCode in setOf("hi", "en", "hi-en")) languageCode else "hi"
            val payload = mapOf<String, Any?>(
                "userId" to uid,
                "query" to sanitizeNoSecrets(query).take(400).ifBlank { "Research Query" },
                "languageCode" to safeLang,
                "summary" to sanitizeNoSecrets(summary).take(6000).ifBlank { "Summary unavailable." },
                "comparisonSummary" to comparisonSummary?.let { sanitizeNoSecrets(it).take(4000) }?.takeIf { it.isNotBlank() },
                "sourceUrls" to sourceUrls.map { it.trim().take(2048) }.filter { it.startsWith("http") }.take(15),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAutomationTask(docId: String): Result<Unit> {
        val cleanId = sanitizeDocId(docId)
        var docPath = "users/${auth.currentUser?.uid ?: "signed_out"}/automation_tasks/$cleanId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("automation_tasks").document(cleanId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllAutomationHistory(): Result<Unit> {
        var colPath = "users/${auth.currentUser?.uid ?: "signed_out"}/automation_tasks"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("automation_tasks")
            colPath = colRef.path
            val docs = colRef.get().await().documents
            if (docs.isNotEmpty()) {
                val batch = db.batch()
                docs.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    private fun DocumentSnapshot.toAutomationHistoryRecord(): AutomationHistoryRecord? {
        val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return AutomationHistoryRecord(
            id = id,
            userId = data["userId"] as? String ?: "",
            taskId = data["taskId"] as? String ?: id,
            command = data["command"] as? String ?: "",
            category = data["category"] as? String ?: "ANDROID_ACTION",
            status = data["status"] as? String ?: "QUEUED",
            progressPercent = (data["progressPercent"] as? Number)?.toInt() ?: 0,
            stepsCompleted = (data["stepsCompleted"] as? Number)?.toInt() ?: 0,
            totalSteps = (data["totalSteps"] as? Number)?.toInt() ?: 0,
            startTimeMs = (data["startTimeMs"] as? Number)?.toLong() ?: 0L,
            completionTimeMs = (data["completionTimeMs"] as? Number)?.toLong(),
            targetUrl = data["targetUrl"] as? String,
            finalResultSummary = data["finalResultSummary"] as? String,
            errorSummary = data["errorSummary"] as? String,
            sourceUrls = (data["sourceUrls"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            stepTitles = (data["stepTitles"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            createdAt = data["createdAt"] as? Timestamp,
            updatedAt = data["updatedAt"] as? Timestamp
        )
    }

    private fun DocumentSnapshot.toResearchNoteRecord(): ResearchNoteRecord? {
        val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return ResearchNoteRecord(
            id = id,
            userId = data["userId"] as? String ?: "",
            query = data["query"] as? String ?: "",
            languageCode = data["languageCode"] as? String ?: "hi",
            summary = data["summary"] as? String ?: "",
            comparisonSummary = data["comparisonSummary"] as? String,
            sourceUrls = (data["sourceUrls"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            createdAt = data["createdAt"] as? Timestamp,
            updatedAt = data["updatedAt"] as? Timestamp
        )
    }

    companion object {
        private val DOC_ID_REGEX = Regex("[^a-zA-Z0-9_\\-]")
        private val SECRET_VALUE_REGEX = Regex("(?i)(password|passwd|secret|token|cookie|otp|cvv|pin)\\s*[:=]\\s*[^\\s,;]+")

        private val ALLOWED_CATEGORIES = setOf(
            "BROWSER_RESEARCH",
            "YOUTUBE_AUTOMATION",
            "WEBSITE_CONTROL",
            "FORM_INTERACTION",
            "ANDROID_ACTION",
            "AI_CONVERSATION",
            "UNSUPPORTED"
        )
        private val ALLOWED_STATUSES = setOf(
            "QUEUED",
            "PLANNING",
            "AWAITING_APPROVAL",
            "RUNNING",
            "PAUSED",
            "NEEDS_USER",
            "COMPLETED",
            "FAILED",
            "CANCELLED"
        )
        private val TERMINAL_STATUSES = setOf("COMPLETED", "FAILED", "CANCELLED")

        fun sanitizeDocId(raw: String): String =
            raw.trim().replace(DOC_ID_REGEX, "_").take(128).ifBlank { "task_${System.currentTimeMillis()}" }

        /**
         * Ensures no passwords, tokens, cookies, or OTP secrets are ever written to Firestore/Room history.
         */
        fun sanitizeNoSecrets(raw: String): String =
            raw.replace(SECRET_VALUE_REGEX) { match ->
                val key = match.groupValues[1]
                "$key=[REDACTED]"
            }
    }
}
