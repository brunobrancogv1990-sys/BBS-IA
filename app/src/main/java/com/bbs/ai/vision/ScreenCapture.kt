package com.bbs.ai.vision

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CompletableDeferred
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Captura de tela com consentimento (MediaProjection).
 *
 * Cada captura pede a autorização do Android na tela: o Bruno vê o
 * pedido do sistema e decide. Sem consentimento, nada é capturado —
 * nunca há captura escondida. A imagem é reduzida, salva na pasta do
 * aplicativo e devolvida para análise de visão.
 */
object ScreenCapture {

    /** Resultado pendente da captura atual (uma por vez). */
    @Volatile
    var pending: CompletableDeferred<Result<File>>? = null

    /** Pede a captura abrindo a tela de consentimento do Android. */
    suspend fun capture(context: Context): Result<File> {
        val deferred = CompletableDeferred<Result<File>>()
        pending = deferred
        val intent = Intent(context, CaptureConsentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return try {
            kotlinx.coroutines.withTimeout(120_000) { deferred.await() }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "A captura de tela não foi concluída (consentimento não " +
                        "confirmado ou tempo esgotado)."
                )
            )
        } finally {
            if (pending === deferred) pending = null
        }
    }
}

class CaptureConsentActivity : ComponentActivity() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            finishWith(
                Result.failure(
                    IllegalStateException(
                        "Você não autorizou a captura de tela, então nada foi capturado."
                    )
                )
            )
            return@registerForActivityResult
        }
        try {
            CaptureForegroundService.start(this)
            captureFrame(result.resultCode, result.data!!)
        } catch (e: Exception) {
            finishWith(Result.failure(e))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val manager = getSystemService(MediaProjectionManager::class.java)
        consentLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun captureFrame(resultCode: Int, data: Intent) {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val mediaProjection = manager.getMediaProjection(resultCode, data)
            ?: throw IllegalStateException("O Android não liberou a captura de tela.")
        projection = mediaProjection

        // Android 14+ exige registrar o callback antes de criar o display.
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                releaseCapture()
            }
        }, Handler(Looper.getMainLooper()))

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val density = metrics.densityDpi

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        var captured = false
        reader.setOnImageAvailableListener({ r ->
            if (captured) return@setOnImageAvailableListener
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            captured = true
            try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val bitmap = Bitmap.createBitmap(
                    width + rowPadding / pixelStride,
                    height,
                    Bitmap.Config.ARGB_8888
                )
                bitmap.copyPixelsFromBuffer(buffer)
                val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height)
                val scaled = scaleDown(cropped, maxWidth = 1280)
                val file = saveJpeg(scaled)
                finishWith(Result.success(file))
            } catch (e: Exception) {
                finishWith(Result.failure(e))
            } finally {
                image.close()
            }
        }, Handler(Looper.getMainLooper()))

        virtualDisplay = mediaProjection.createVirtualDisplay(
            "BBS IA — captura de tela",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            Handler(Looper.getMainLooper())
        )

        // Se nenhum quadro chegar, encerra com erro claro.
        Handler(Looper.getMainLooper()).postDelayed({
            if (!captured) {
                finishWith(
                    Result.failure(
                        IllegalStateException(
                            "A tela não pôde ser capturada agora. Tente de novo " +
                                "com o aplicativo visível."
                        )
                    )
                )
            }
        }, 10_000)
    }

    private fun scaleDown(bitmap: Bitmap, maxWidth: Int): Bitmap {
        if (bitmap.width <= maxWidth) return bitmap
        val ratio = maxWidth.toFloat() / bitmap.width
        val newHeight = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, maxWidth, newHeight, true)
    }

    private fun saveJpeg(bitmap: Bitmap): File {
        val dir = File(filesDir, "capturas").apply { mkdirs() }
        val file = File(dir, "tela-${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
        }
        return file
    }

    private fun releaseCapture() {
        try {
            virtualDisplay?.release()
        } catch (e: Exception) {
            // já liberado
        }
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (e: Exception) {
            // já fechado
        }
        imageReader = null
        try {
            projection?.stop()
        } catch (e: Exception) {
            // já parado
        }
        projection = null
    }

    private fun finishWith(result: Result<File>) {
        ScreenCapture.pending?.complete(result)
        releaseCapture()
        CaptureForegroundService.stop(this)
        finish()
    }

    companion object {
        /** JPEG -> base64 para enviar ao modelo de visão. */
        fun fileToBase64(file: File): String {
            val bytes = file.readBytes()
            return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        }

        /** Bytes JPEG de um bitmap (uso futuro/testes). */
        fun bitmapToJpegBytes(bitmap: Bitmap): ByteArray {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
            return out.toByteArray()
        }

        val requiresForegroundService: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }
}

/**
 * Serviço em primeiro plano exigido pelo Android 14+ durante a captura
 * de tela (tipo mediaProjection), com notificação visível. Sobe só
 * durante a captura autorizada e para em seguida.
 */
class CaptureForegroundService : android.app.Service() {

    override fun onBind(intent: Intent?): android.os.IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        com.bbs.ai.missions.MissionNotifications.ensureChannel(this)
        val notification = androidx.core.app.NotificationCompat.Builder(
            this,
            com.bbs.ai.missions.MissionNotifications.CHANNEL_ID
        )
            .setSmallIcon(com.bbs.ai.R.mipmap.ic_launcher)
            .setContentTitle("BBS IA capturando a tela")
            .setContentText("Captura autorizada por você, só desta vez.")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val NOTIFICATION_ID = 43000

        fun start(context: Context) {
            val intent = Intent(context, CaptureForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CaptureForegroundService::class.java))
        }
    }
}
