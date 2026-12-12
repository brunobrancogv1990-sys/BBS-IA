package com.bbs.ai.domain.tools

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.core.content.FileProvider
import com.bbs.ai.voice.VoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Multimídia (v4):
 * - gerar_imagem: serviço gratuito sem chave (Pollinations), imagem
 *   salva nos arquivos do aplicativo. Se o serviço falhar, erro honesto.
 * - criar_video_apresentacao: MP4 real gerado NO aparelho (MediaCodec
 *   + MediaMuxer) com sequência de imagens e legendas queimadas.
 *   Não é filmagem nem vídeo de IA pago — é apresentação em vídeo.
 * - exportar_narracao: narração em português (TTS do Android) salva
 *   em arquivo de áudio compartilhável.
 */

private fun mediaHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(120, TimeUnit.SECONDS)
    .build()

/** Baixa uma imagem do serviço gratuito; devolve bytes ou lança erro pt-BR. */
suspend fun downloadGeneratedImage(
    prompt: String,
    width: Int,
    height: Int
): ByteArray = withContext(Dispatchers.IO) {
    val encoded = URLEncoder.encode(prompt, "UTF-8").replace("+", "%20")
    val seed = (prompt.hashCode() and 0x7fffffff) % 100000
    val url = "https://image.pollinations.ai/prompt/$encoded" +
        "?width=$width&height=$height&nologo=true&seed=$seed&model=flux&enhance=true&referrer=bbs-ia"
    // O serviço gratuito limita pedidos seguidos (HTTP 402/429): tenta
    // de novo com espera crescente antes de desistir.
    var ultimoErro = ""
    for (tentativa in 1..4) {
        if (tentativa > 1) {
            kotlinx.coroutines.delay(16_000L * (tentativa - 1))
        }
        val request = Request.Builder().url(url)
            .header("User-Agent", "BBS-IA/4.0 (Android)")
            .build()
        try {
            val resultado = mediaHttpClient().newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    ultimoErro = "HTTP ${response.code}"
                    null
                } else {
                    val bytes = response.body?.bytes()
                    if (bytes == null || bytes.size < 1000 ||
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null
                    ) {
                        ultimoErro = "resposta que não é imagem válida"
                        null
                    } else {
                        bytes
                    }
                }
            }
            if (resultado != null) return@withContext resultado
        } catch (e: Exception) {
            ultimoErro = e.message ?: "falha de conexão"
        }
    }
    throw IllegalStateException(
        "O serviço gratuito de imagens não respondeu após 4 tentativas " +
            "($ultimoErro). Tente de novo em alguns minutos ou " +
            "simplifique a descrição."
    )
}

fun slugifyFileName(text: String, fallback: String): String {
    val slug = text.lowercase()
        .replace(Regex("[áàâã]"), "a").replace(Regex("[éê]"), "e")
        .replace(Regex("[í]"), "i").replace(Regex("[óôõ]"), "o")
        .replace(Regex("[ú]"), "u").replace("ç", "c")
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(40)
    return slug.ifBlank { fallback }
}

class GenerateImageTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "gerar_imagem"
    override val description =
        "Cria uma imagem original (ilustração, capa, anúncio, logotipo simples) " +
            "com serviço gratuito e salva na pasta imagens/ do aplicativo. " +
            "Descreva a imagem com detalhes; descrição em inglês costuma " +
            "funcionar melhor no gerador."
    override val parametersSchema = """
        {"type":"object","properties":{
          "descricao":{"type":"string","description":"Descrição detalhada da imagem a criar."},
          "nome":{"type":"string","description":"Nome do arquivo sem extensão (opcional)."},
          "formato":{"type":"string","description":"quadrado, retrato (vertical, p/ redes sociais) ou paisagem. Padrão: quadrado."}
        },"required":["descricao"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Gerar imagem: ${arguments.optString("descricao").take(80)}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val description = arguments.requireString("descricao")
        val (width, height) = when (arguments.optStringOrNull("formato")?.lowercase()) {
            "retrato", "vertical" -> 768 to 1024
            "paisagem", "horizontal" -> 1024 to 768
            else -> 1024 to 1024
        }
        return try {
            val bytes = downloadGeneratedImage(description, width, height)
            val baseName = slugifyFileName(
                arguments.optStringOrNull("nome") ?: description, "imagem"
            )
            val dir = workspace.subdir("imagens")
            var file = File(dir, "$baseName.jpg")
            var counter = 2
            while (file.exists()) {
                file = File(dir, "$baseName-$counter.jpg")
                counter++
            }
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            ToolResult.ok(
                "Imagem criada e salva em imagens/${file.name} " +
                    "(${formatSize(file.length())}, ${width}x$height). " +
                    "Posso compartilhar com compartilhar_arquivo " +
                    "(nome: imagens/${file.name}), se você autorizar."
            )
        } catch (e: Exception) {
            ToolResult.error(
                "Não consegui gerar a imagem: ${e.message ?: "erro inesperado"}. " +
                    "Confira a internet e tente de novo."
            )
        }
    }
}

/** Uma cena do vídeo de apresentação. */
data class VideoScene(val legenda: String, val promptImagem: String)

class CreatePresentationVideoTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "criar_video_apresentacao"
    override val description =
        "Cria um vídeo MP4 de apresentação no próprio aparelho: sequência de " +
            "imagens geradas com legendas em português (vertical 540x960, " +
            "pronto para redes sociais). Informe o título e as cenas " +
            "(legenda + descrição da imagem de cada cena)."
    override val parametersSchema = """
        {"type":"object","properties":{
          "titulo":{"type":"string","description":"Título do vídeo."},
          "cenas":{"type":"array","description":"Cenas do vídeo (2 a 8).",
            "items":{"type":"object","properties":{
              "legenda":{"type":"string","description":"Texto da legenda na tela (português, curto)."},
              "imagem":{"type":"string","description":"Descrição da imagem da cena."}
            },"required":["legenda","imagem"]}},
          "segundos_por_cena":{"type":"integer","description":"Segundos por cena (2 a 5, padrão 3)."}
        },"required":["titulo","cenas"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Criar vídeo de apresentação: ${arguments.optString("titulo").take(70)}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val title = arguments.requireString("titulo")
        val scenesJson = arguments.optJSONArray("cenas")
            ?: return ToolResult.error("Informe as cenas do vídeo (legenda + imagem).")
        val scenes = mutableListOf<VideoScene>()
        for (i in 0 until scenesJson.length()) {
            val item = scenesJson.optJSONObject(i) ?: continue
            val legenda = item.optString("legenda").trim()
            val imagem = item.optString("imagem").trim()
            if (legenda.isNotEmpty() && imagem.isNotEmpty()) {
                scenes.add(VideoScene(legenda, imagem))
            }
        }
        if (scenes.size < 2) {
            return ToolResult.error(
                "O vídeo precisa de pelo menos 2 cenas com legenda e descrição de imagem."
            )
        }
        val limitedScenes = scenes.take(8)
        val secondsPerScene = arguments.optInt("segundos_por_cena", 3).coerceIn(2, 5)
        return try {
            val frames = mutableListOf<Bitmap>()
            var fallbackScenes = 0
            for (scene in limitedScenes) {
                val bitmap = try {
                    val bytes = downloadGeneratedImage(scene.promptImagem, 540, 960)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } catch (e: Exception) {
                    null
                }
                val base = if (bitmap != null) {
                    Bitmap.createScaledBitmap(bitmap, 540, 960, true)
                } else {
                    fallbackScenes++
                    solidBackgroundBitmap(540, 960, title)
                }
                frames.add(drawCaption(base, scene.legenda))
            }
            val dir = workspace.subdir("videos")
            val baseName = slugifyFileName(title, "video")
            var file = File(dir, "$baseName.mp4")
            var counter = 2
            while (file.exists()) {
                file = File(dir, "$baseName-$counter.mp4")
                counter++
            }
            withContext(Dispatchers.Default) {
                VideoComposer.encodeMp4(frames, secondsPerScene, file)
            }
            frames.forEach { it.recycle() }
            val fallbackNote = if (fallbackScenes > 0) {
                " Em $fallbackScenes cena(s) o serviço de imagens falhou e usei " +
                    "fundo com o título (o vídeo foi gerado mesmo assim)."
            } else {
                ""
            }
            ToolResult.ok(
                "Vídeo criado: videos/${file.name} (${formatSize(file.length())}, " +
                    "${limitedScenes.size} cenas, ${limitedScenes.size * secondsPerScene}s, " +
                    "vertical 540x960 com legendas).$fallbackNote Posso compartilhar " +
                    "com compartilhar_arquivo (nome: videos/${file.name}), se autorizar."
            )
        } catch (e: Exception) {
            ToolResult.error(
                "Não consegui criar o vídeo: ${e.message ?: "erro inesperado"}. " +
                    "Confira a internet (imagens) e tente de novo."
            )
        }
    }

    private fun solidBackgroundBitmap(width: Int, height: Int, title: String): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(11, 31, 58))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        drawWrappedText(canvas, title, width / 2f, height / 3f, width - 80, paint)
        return bitmap
    }

    private fun drawCaption(source: Bitmap, caption: String): Bitmap {
        val bitmap = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(bitmap)
        val barHeight = 190
        val barPaint = Paint().apply { color = Color.argb(190, 0, 0, 0) }
        canvas.drawRect(
            0f, (bitmap.height - barHeight).toFloat(),
            bitmap.width.toFloat(), bitmap.height.toFloat(), barPaint
        )
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 40f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        drawWrappedText(
            canvas, caption, bitmap.width / 2f,
            bitmap.height - barHeight + 62f, bitmap.width - 60, textPaint
        )
        return bitmap
    }

    private fun drawWrappedText(
        canvas: Canvas, text: String, centerX: Float, startY: Float,
        maxWidth: Int, paint: Paint
    ) {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) > maxWidth && current.isNotEmpty()) {
                lines.add(current.toString())
                current = StringBuilder(word)
            } else {
                current = StringBuilder(candidate)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        var y = startY
        lines.take(3).forEach { line ->
            canvas.drawText(line, centerX, y, paint)
            y += paint.textSize * 1.25f
        }
    }
}

/**
 * Codificador MP4 local (H.264 via MediaCodec + MediaMuxer).
 * Cada imagem vira [secondsPerScene] segundos a 10 fps.
 */
object VideoComposer {

    private const val FPS = 10
    private const val BITRATE = 1_500_000

    fun encodeMp4(frames: List<Bitmap>, secondsPerScene: Int, output: File) {
        require(frames.isNotEmpty()) { "Sem imagens para o vídeo." }
        val width = frames.first().width
        val height = frames.first().height
        val format = MediaFormat.createVideoFormat(
            MediaFormat.MIMETYPE_VIDEO_AVC, width, height
        ).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var muxer: MediaMuxer? = null
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIndex = -1
            var muxerStarted = false
            val bufferInfo = MediaCodec.BufferInfo()
            val framesPerScene = FPS * secondsPerScene
            val totalFrames = frames.size * framesPerScene
            var inputFrame = 0
            var outputDone = false
            while (!outputDone) {
                if (inputFrame < totalFrames) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val image = codec.getInputImage(inputIndex)
                            ?: throw IllegalStateException("Codificador sem imagem de entrada.")
                        val bitmap = frames[inputFrame / framesPerScene]
                        fillYuv420(image, bitmap)
                        val presentationUs = inputFrame * 1_000_000L / FPS
                        codec.queueInputBuffer(inputIndex, 0, 0, presentationUs, 0)
                        inputFrame++
                        if (inputFrame == totalFrames) {
                            val eosIndex = codec.dequeueInputBuffer(10_000)
                            if (eosIndex >= 0) {
                                codec.queueInputBuffer(
                                    eosIndex, 0, 0,
                                    totalFrames * 1_000_000L / FPS,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                            }
                        }
                    }
                }
                var outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                while (outputIndex >= 0) {
                    val encoded = codec.getOutputBuffer(outputIndex)
                    if (encoded != null && bufferInfo.size > 0 && muxerStarted) {
                        encoded.position(bufferInfo.offset)
                        encoded.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encoded, bufferInfo)
                    }
                    val isEos = bufferInfo.flags and
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(outputIndex, false)
                    if (isEos) {
                        outputDone = true
                        break
                    }
                    outputIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                }
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
            }
        } finally {
            try {
                codec.stop()
            } catch (e: Exception) {
                // Codificador já parado.
            }
            codec.release()
            try {
                muxer?.stop()
            } catch (e: Exception) {
                // Muxer sem amostras; o erro original é o que importa.
            }
            muxer?.release()
        }
        if (!output.exists() || output.length() == 0L) {
            throw IllegalStateException("O codificador não gerou o arquivo de vídeo.")
        }
    }

    /** Converte Bitmap ARGB para os planos YUV420 da imagem do codec. */
    private fun fillYuv420(image: android.media.Image, bitmap: Bitmap) {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val planes = image.planes
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val yBuffer = yPlane.buffer
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer
        for (row in 0 until height) {
            for (col in 0 until width) {
                val pixel = pixels[row * width + col]
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yBuffer.put(
                    row * yPlane.rowStride + col * yPlane.pixelStride,
                    y.coerceIn(0, 255).toByte()
                )
                if (row % 2 == 0 && col % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    val chromaIndex = (row / 2) * uPlane.rowStride +
                        (col / 2) * uPlane.pixelStride
                    uBuffer.put(chromaIndex, u.coerceIn(0, 255).toByte())
                    vBuffer.put(
                        (row / 2) * vPlane.rowStride + (col / 2) * vPlane.pixelStride,
                        v.coerceIn(0, 255).toByte()
                    )
                }
            }
        }
    }
}

/** Exporta narração em português (TTS do Android) para arquivo .wav. */
class ExportNarrationTool(
    private val workspace: FileWorkspace,
    private val voiceManager: VoiceManager
) : AiTool {
    override val name = "exportar_narracao"
    override val description =
        "Gera um arquivo de áudio com narração em português do texto informado " +
            "(voz do Android), salvo na pasta audios/ para compartilhar ou usar " +
            "em vídeo."
    override val parametersSchema = """
        {"type":"object","properties":{
          "texto":{"type":"string","description":"Texto a narrar (português)."},
          "nome":{"type":"string","description":"Nome do arquivo sem extensão (opcional)."}
        },"required":["texto"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Exportar narração: ${arguments.optString("texto").take(70)}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val text = arguments.requireString("texto")
        val dir = workspace.subdir("audios")
        val baseName = slugifyFileName(
            arguments.optStringOrNull("nome") ?: text, "narracao"
        )
        var file = File(dir, "$baseName.wav")
        var counter = 2
        while (file.exists()) {
            file = File(dir, "$baseName-$counter.wav")
            counter++
        }
        val result = voiceManager.synthesizeToFile(text, file)
        return result.fold(
            onSuccess = {
                ToolResult.ok(
                    "Narração salva em audios/${file.name} (${formatSize(file.length())}). " +
                        "Posso compartilhar com compartilhar_arquivo " +
                        "(nome: audios/${file.name}), se autorizar."
                )
            },
            onFailure = { error ->
                ToolResult.error(
                    "Não consegui exportar a narração: " +
                        (error.message ?: "o sintetizador de voz não respondeu") +
                        ". Confira se a voz em português está instalada no aparelho."
                )
            }
        )
    }
}

/**
 * postar_instagram: abre o Instagram já com a foto/vídeo criado e a
 * legenda pronta, na tela de publicação. O toque final em "Compartilhar"
 * é do Bruno (o Instagram não permite publicar por fora sem a API
 * oficial dele) — nada é publicado sem ele ver e confirmar.
 */
class PostInstagramTool(
    private val context: Context,
    private val workspace: FileWorkspace
) : AiTool {
    override val name = "postar_rede_social"
    override val description =
        "Abre a rede social pedida (Instagram, TikTok, Facebook, WhatsApp, " +
            "YouTube, Kwai, Threads ou X) com uma foto ou vídeo já criado " +
            "(arquivo da pasta do aplicativo, ex.: videos/meu-video.mp4 ou " +
            "imagens/foto.jpg) e a legenda pronta, na tela de publicação. " +
            "Use depois de criar o conteúdo quando o Bruno pedir para " +
            "postar em qualquer rede social. O toque final em " +
            "Compartilhar/Publicar é dele."
    override val parametersSchema = """
        {"type":"object","properties":{
          "arquivo":{"type":"string","description":"Caminho do arquivo criado, ex.: videos/achadinhos.mp4 ou imagens/capa.jpg."},
          "rede":{"type":"string","description":"Rede social: instagram, tiktok, facebook, whatsapp, youtube, kwai, threads ou x. Padrão: instagram."},
          "legenda":{"type":"string","description":"Legenda completa da publicação, com hashtags."}
        },"required":["arquivo"]}
    """.trimIndent()
    override val category = ToolCategory.SENSIVEL

    override fun describeAction(arguments: JSONObject): String =
        "Abrir ${arguments.optString("rede").ifBlank { "instagram" }} " +
            "para publicar: ${arguments.optString("arquivo")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val path = arguments.requireString("arquivo").trim().trimStart('/')
        val file = File(workspace.root, path)
        if (!file.canonicalPath.startsWith(workspace.root.canonicalPath)) {
            return ToolResult.error("Caminho inválido: $path")
        }
        if (!file.exists()) {
            return ToolResult.error(
                "Arquivo \"$path\" não encontrado. Crie a foto/vídeo antes " +
                    "ou confira com listar_arquivos."
            )
        }
        val mime = when (file.extension.lowercase()) {
            "mp4" -> "video/mp4"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            else -> return ToolResult.error(
                "Só dá para postar foto (jpg/png) ou vídeo (mp4) em rede social."
            )
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context, "com.bbs.ai.fileprovider", file
            )
            val rede = arguments.optStringOrNull("rede")?.lowercase()?.trim()
                ?: "instagram"
            val pacote = when (rede) {
                "instagram", "insta" -> "com.instagram.android"
                "tiktok", "tik tok" -> "com.zhiliaoapp.musically"
                "facebook", "face" -> "com.facebook.katana"
                "whatsapp", "whats", "zap" -> "com.whatsapp"
                "youtube" -> "com.google.android.youtube"
                "kwai" -> "com.kwai.video"
                "threads" -> "com.instagram.barcelona"
                "x", "twitter" -> "com.twitter.android"
                else -> return ToolResult.error(
                    "Rede \"$rede\" não reconhecida. Use instagram, tiktok, " +
                        "facebook, whatsapp, youtube, kwai, threads ou x."
                )
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                setPackage(pacote)
                putExtra(Intent.EXTRA_STREAM, uri)
                val legenda = arguments.optStringOrNull("legenda")
                if (!legenda.isNullOrBlank()) {
                    putExtra(Intent.EXTRA_TEXT, legenda)
                }
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK
                )
            }
            context.startActivity(intent)
            ToolResult.ok(
                "Rede social ($rede) aberta com \"${file.name}\" e a legenda " +
                    "pronta na tela de publicação. Avise o Bruno para " +
                    "conferir e tocar em Compartilhar/Publicar."
            )
        } catch (e: Exception) {
            ToolResult.error(
                "Não consegui abrir a rede social (está instalada e logada?): " +
                    (e.message ?: "erro desconhecido")
            )
        }
    }
}
