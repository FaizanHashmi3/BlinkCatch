package com.blinkcatch.app.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blinkcatch.app.model.FormatPresets
import com.blinkcatch.app.service.DownloadService
import com.blinkcatch.app.utils.ChatLinkInspector
import com.blinkcatch.app.utils.HttpFetchUtils
import com.blinkcatch.app.utils.LinkCheck
import com.blinkcatch.app.utils.OpenGraphPreview
import com.blinkcatch.app.utils.OpenGraphParser
import com.blinkcatch.app.utils.PinterestExtractor
import com.blinkcatch.app.utils.UrlExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class ChatDownloadState { IDLE, STARTING, STARTED }

data class ChatOption(
    val id: String,
    val label: String,
    val description: String,
    val formatSpec: String,
    val isAudioOnly: Boolean = false,
    val isPhoto: Boolean = false
)

sealed class ChatMessage {
    abstract val id: String

    data class User(override val id: String, val text: String) : ChatMessage()

    data class Thinking(override val id: String, val status: String) : ChatMessage()

    data class AssistantText(override val id: String, val text: String) : ChatMessage()

    data class AssistantInfo(
        override val id: String,
        val title: String,
        val body: String
    ) : ChatMessage()

    data class AssistantNotice(
        override val id: String,
        val text: String,
        val showDownloads: Boolean = false
    ) : ChatMessage()

    data class AssistantError(
        override val id: String,
        val title: String,
        val message: String
    ) : ChatMessage()

    data class AssistantOptions(
        override val id: String,
        val platform: String,
        val title: String,
        val subtitle: String,
        val thumbnailUrl: String?,
        val durationText: String?,
        val note: String?,
        val isPhoto: Boolean,
        val photoCount: Int,
        val options: List<ChatOption>,
        val selectedOptionId: String,
        val downloadState: ChatDownloadState,
        val resolvedUrl: String,
        val directUrl: String?,
        val downloadTitle: String
    ) : ChatMessage()
}

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val isBusy: Boolean = false
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var inspectionJob: Job? = null
    private var inspectionGeneration = 0

    fun setInput(value: String) {
        _state.update { it.copy(input = value.take(4096)) }
    }

    fun send() {
        val snapshot = _state.value
        if (snapshot.isBusy) return

        val raw = snapshot.input.trim()
        if (raw.isBlank()) {
            appendError(
                title = "Nothing to send",
                message = "Paste a public video, pin, reel, or post link and I'll get it ready."
            )
            return
        }

        _state.update { it.copy(input = "") }

        when (val check = ChatLinkInspector.inspect(raw)) {
            is LinkCheck.Invalid -> {
                appendUser(raw)
                appendError(check.title, check.message)
            }
            is LinkCheck.Blocked -> {
                appendUser(raw)
                appendError("Unauthorized platform", check.message)
            }
            is LinkCheck.Valid -> {
                appendUser(check.cleanUrl)
                startInspection(check)
            }
        }
    }

    fun selectOption(messageId: String, optionId: String) {
        _state.update { current ->
            current.copy(
                messages = current.messages.map { message ->
                    if (message is ChatMessage.AssistantOptions &&
                        message.id == messageId &&
                        message.downloadState == ChatDownloadState.IDLE
                    ) {
                        message.copy(selectedOptionId = optionId)
                    } else {
                        message
                    }
                }
            )
        }
    }

    fun startDownload(messageId: String) {
        val message = _state.value.messages
            .filterIsInstance<ChatMessage.AssistantOptions>()
            .firstOrNull { it.id == messageId }
            ?: return
        if (message.downloadState != ChatDownloadState.IDLE) return

        val option = message.options.firstOrNull { it.id == message.selectedOptionId }
            ?: message.options.firstOrNull()
            ?: return

        setDownloadState(messageId, ChatDownloadState.STARTING)

        try {
            DownloadService.startDownload(
                context = getApplication<Application>(),
                url = message.resolvedUrl,
                formatSpec = option.formatSpec,
                title = message.downloadTitle,
                isAudio = option.isAudioOnly,
                directUrl = message.directUrl
            )
            setDownloadState(messageId, ChatDownloadState.STARTED)
            append(
                ChatMessage.AssistantNotice(
                    id = newId(),
                    text = downloadConfirmation(message, option),
                    showDownloads = true
                )
            )
        } catch (e: Exception) {
            setDownloadState(messageId, ChatDownloadState.IDLE)
            appendError(
                title = "Couldn't start the download",
                message = e.message?.takeIf { it.isNotBlank() }
                    ?: "Please try again in a moment."
            )
        }
    }

    fun newChat() {
        inspectionGeneration++
        inspectionJob?.cancel()
        inspectionJob = null
        _state.value = ChatUiState()
    }

    fun showHowItWorks() {
        append(
            ChatMessage.AssistantInfo(
                id = newId(),
                title = "How Lanv AI works",
                body = "1. Paste a public link in the chat.\n" +
                    "2. I detect the platform and show the available qualities.\n" +
                    "3. Pick a quality and tap Download.\n" +
                    "4. The file is saved to Downloads/Lanv AI and appears in your gallery or music app.\n\n" +
                    "Tip: You can also share a link to Lanv AI from any app."
            )
        )
    }

    fun showSupportedPlatforms() {
        append(
            ChatMessage.AssistantInfo(
                id = newId(),
                title = "Supported platforms",
                body = "YouTube, Instagram, Pinterest (video & photo), TikTok, Reddit, Threads, " +
                    "LinkedIn, X (Twitter), Facebook, Vimeo, Dailymotion, SoundCloud and most public sites.\n\n" +
                    "DRM or paid platforms like Netflix, Prime Video, Disney+, Hotstar, Spotify and " +
                    "Apple TV are not supported."
            )
        )
    }

    private fun startInspection(check: LinkCheck.Valid) {
        inspectionJob?.cancel()
        val generation = ++inspectionGeneration
        val thinkingId = newId()
        val initialStatus = when {
            check.isDirectImage -> "Checking the image…"
            check.isPinterest -> "Reading the Pinterest pin…"
            else -> "Analyzing the link…"
        }

        _state.update {
            it.copy(
                isBusy = true,
                messages = it.messages + ChatMessage.Thinking(thinkingId, initialStatus)
            )
        }

        inspectionJob = viewModelScope.launch {
            val result = try {
                inspectLink(check) { status -> updateThinking(thinkingId, status) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChatMessage.AssistantError(
                    id = newId(),
                    title = "Couldn't read that link",
                    message = e.message?.takeIf { it.isNotBlank() }
                        ?: "The link may be private, removed, or the connection timed out. Try again or use a public link."
                )
            }

            if (generation != inspectionGeneration) return@launch

            _state.update { current ->
                current.copy(
                    isBusy = false,
                    messages = current.messages.filterNot { it.id == thinkingId } + result
                )
            }
        }
    }

    private suspend fun inspectLink(
        check: LinkCheck.Valid,
        status: (String) -> Unit
    ): ChatMessage = withContext(Dispatchers.IO) {
        var resolvedUrl = check.cleanUrl
        var directUrl: String? = null
        var isPhoto = check.isDirectImage
        var photoCount = if (isPhoto) 1 else 0
        var title: String? = null
        var subtitle: String? = null
        var thumbnailUrl: String? = null
        var note: String? = null
        var pinTypeUnknown = false

        if (check.isDirectImage) {
            status("Checking the image…")
            title = "Image"
            subtitle = UrlExtractor.extractHost(check.cleanUrl)
            thumbnailUrl = check.cleanUrl
            directUrl = check.cleanUrl
        } else if (check.isPinterest) {
            status("Resolving the Pinterest link…")
            resolvedUrl = runCatching {
                PinterestExtractor.resolveCanonicalUrl(check.cleanUrl)
            }.getOrDefault(check.cleanUrl)

            status("Reading the pin…")
            val pin = runCatching { PinterestExtractor.extract(resolvedUrl) }.getOrNull()
            if (pin != null) {
                title = pin.title
                subtitle = pin.uploader
                thumbnailUrl = pin.thumbnailUrl
                isPhoto = pin.isPhoto
                photoCount = pin.imageUrls.size
                directUrl = if (pin.isPhoto && pin.imageUrls.size > 1) null else pin.primaryUrl
            } else {
                pinTypeUnknown = true
                status("Loading a quick preview…")
                val preview = fetchPreview(resolvedUrl)
                title = preview?.title
                subtitle = preview?.siteName
                thumbnailUrl = preview?.imageUrl
                note = "I couldn't detect whether this pin is a video or a photo. " +
                    "Choose Video for video pins or Photo for image pins."
            }
        } else {
            status("Loading a quick preview…")
            val preview = fetchPreview(check.cleanUrl)
            title = preview?.title
            subtitle = preview?.siteName
            thumbnailUrl = preview?.imageUrl
            if (preview == null) {
                note = "Preview unavailable. I can still download the best available quality."
            }
        }

        val displayTitle = title?.trim()?.takeIf { it.isNotBlank() }
            ?: defaultTitle(check.platform, isPhoto, pinTypeUnknown)
        val displaySubtitle = subtitle?.trim()?.takeIf { it.isNotBlank() }
            ?: UrlExtractor.extractHost(resolvedUrl)

        val options = when {
            isPhoto -> listOf(photoOption(photoCount))
            pinTypeUnknown -> videoOptions() + photoOption(0)
            else -> videoOptions()
        }

        ChatMessage.AssistantOptions(
            id = newId(),
            platform = check.platform,
            title = displayTitle,
            subtitle = displaySubtitle,
            thumbnailUrl = thumbnailUrl,
            durationText = null,
            note = note,
            isPhoto = isPhoto,
            photoCount = photoCount,
            options = options,
            selectedOptionId = options.first().id,
            downloadState = ChatDownloadState.IDLE,
            resolvedUrl = resolvedUrl,
            directUrl = directUrl,
            downloadTitle = downloadTitle(check.platform, displayTitle, isPhoto, photoCount)
        )
    }

    private fun fetchPreview(url: String): OpenGraphPreview? {
        val result = HttpFetchUtils.fetchText(url, BROWSER_HEADERS) ?: return null
        if (result.statusCode !in 200..299 || result.body.isBlank()) return null
        return OpenGraphParser.parse(result.body, result.finalUrl)
    }

    private fun videoOptions(): List<ChatOption> {
        return FormatPresets.defaultFormats.map { format ->
            ChatOption(
                id = format.id,
                label = format.label,
                description = format.description,
                formatSpec = format.formatSpec,
                isAudioOnly = format.isAudioOnly
            )
        }
    }

    private fun photoOption(count: Int): ChatOption {
        return ChatOption(
            id = "photo",
            label = "Original Photo",
            description = if (count > 1) "$count full-resolution images" else "Full-resolution JPG",
            formatSpec = FormatPresets.photoFormat.formatSpec,
            isPhoto = true
        )
    }

    private fun defaultTitle(platform: String, isPhoto: Boolean, pinTypeUnknown: Boolean): String {
        return when {
            isPhoto && platform == "Pinterest" -> "Pinterest Photo"
            isPhoto -> "Image"
            pinTypeUnknown && platform == "Pinterest" -> "Pinterest Pin"
            else -> "$platform Media"
        }
    }

    private fun downloadTitle(
        platform: String,
        displayTitle: String,
        isPhoto: Boolean,
        photoCount: Int
    ): String {
        return when {
            isPhoto && platform == "Pinterest" && photoCount > 1 -> "Pinterest Photos"
            isPhoto && platform == "Pinterest" -> "Pinterest Photo"
            isPhoto -> "Image"
            else -> displayTitle
        }
    }

    private fun downloadConfirmation(
        message: ChatMessage.AssistantOptions,
        option: ChatOption
    ): String {
        val savedTo = "Downloads/Lanv AI"
        return when {
            option.isPhoto && message.photoCount > 1 ->
                "Downloading ${message.photoCount} photos in the background. They'll appear in your gallery and in $savedTo."
            option.isPhoto ->
                "Downloading the original photo in the background. It'll appear in your gallery and in $savedTo."
            option.isAudioOnly ->
                "Downloading the MP3 in the background. We'll notify you when it's saved to $savedTo."
            else ->
                "Downloading ${option.label} in the background. We'll notify you when it's saved to $savedTo."
        }
    }

    private fun setDownloadState(messageId: String, state: ChatDownloadState) {
        _state.update { current ->
            current.copy(
                messages = current.messages.map { message ->
                    if (message is ChatMessage.AssistantOptions && message.id == messageId) {
                        message.copy(downloadState = state)
                    } else {
                        message
                    }
                }
            )
        }
    }

    private fun updateThinking(thinkingId: String, status: String) {
        _state.update { current ->
            current.copy(
                messages = current.messages.map { message ->
                    if (message is ChatMessage.Thinking && message.id == thinkingId) {
                        message.copy(status = status)
                    } else {
                        message
                    }
                }
            )
        }
    }

    private fun appendUser(text: String) {
        append(ChatMessage.User(newId(), text))
    }

    private fun appendError(title: String, message: String) {
        append(ChatMessage.AssistantError(newId(), title, message))
    }

    private fun append(message: ChatMessage) {
        _state.update { it.copy(messages = it.messages + message) }
    }

    private fun newId(): String = UUID.randomUUID().toString()

    private companion object {
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        val BROWSER_HEADERS = mapOf(
            "User-Agent" to BROWSER_USER_AGENT,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9"
        )
    }
}
