package com.um.carpool.core.ui

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import java.util.UUID
import kotlinx.coroutines.tasks.await
import org.junit.Assume.assumeTrue

internal class QaFirestore private constructor(
    private val app: FirebaseApp,
    val database: FirebaseFirestore
) {
    suspend fun terminate() {
        try {
            database.terminate().await()
        } finally {
            app.delete()
        }
    }

    companion object {
        fun newProject(): String = "demo-role6-${UUID.randomUUID().toString().take(8)}"

        fun port(argument: String): Int {
            val port = InstrumentationRegistry.getArguments().getString(argument)?.toIntOrNull()
            assumeTrue("Start the local QA Firestore emulator and pass $argument.", port != null && port in 1024..65535)
            return requireNotNull(port)
        }

        fun open(context: Context, project: String, port: Int): QaFirestore {
            require(project.startsWith("demo-role6-"))
            val options = FirebaseOptions.Builder()
                .setProjectId(project)
                .setApplicationId("1:1234567890:android:1234567890abcdef")
                .setApiKey("local-qa-emulator")
                .build()
            val app = FirebaseApp.initializeApp(context, options, UUID.randomUUID().toString())
            val firestore = FirebaseFirestore.getInstance(app)
            firestore.firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
            firestore.useEmulator("10.0.2.2", port)
            return QaFirestore(app, firestore)
        }
    }
}
