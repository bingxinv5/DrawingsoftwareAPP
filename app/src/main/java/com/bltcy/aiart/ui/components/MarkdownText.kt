package com.bltcy.aiart.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.net.URL

/**
 * 轻量级 Compose Markdown 渲染组件
 * 支持: **粗体**, *斜体*, `行内代码`, ```代码块```, - 列表, > 引用, ### 标题, [链接](url), ~~删除线~~
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontSize: androidx.compose.ui.unit.TextUnit = 15.sp
) {
    // 缓存解析结果，仅当 text 变化时重新解析
    val blocks = remember(text) { parseMarkdownBlocks(text) }

    SelectionContainer {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (block in blocks) {
                when (block) {
                    is MarkdownBlock.CodeBlock -> {
                        CodeBlockView(block.code, block.language)
                    }
                    is MarkdownBlock.ImageBlock -> {
                        MarkdownImageView(block.url, block.altText)
                    }
                    is MarkdownBlock.Paragraph -> {
                        // 检查段落中是否包含内联图片 ![alt](url)
                        val inlineImageRegex = Regex("""!\[([^\]]*)\]\(([^)]+)\)""")
                        if (inlineImageRegex.containsMatchIn(block.text)) {
                            // 分割文本和图片
                            var remaining = block.text
                            while (remaining.isNotEmpty()) {
                                val match = inlineImageRegex.find(remaining)
                                if (match != null) {
                                    // 图片前的文字
                                    val before = remaining.substring(0, match.range.first)
                                    if (before.isNotBlank()) {
                                        Text(
                                            text = parseInlineMarkdown(before, color),
                                            fontSize = fontSize,
                                            lineHeight = fontSize * 1.5f
                                        )
                                    }
                                    // 渲染图片
                                    MarkdownImageView(
                                        url = match.groupValues[2],
                                        altText = match.groupValues[1]
                                    )
                                    remaining = remaining.substring(match.range.last + 1)
                                } else {
                                    if (remaining.isNotBlank()) {
                                        Text(
                                            text = parseInlineMarkdown(remaining, color),
                                            fontSize = fontSize,
                                            lineHeight = fontSize * 1.5f
                                        )
                                    }
                                    remaining = ""
                                }
                            }
                        } else {
                            Text(
                                text = parseInlineMarkdown(block.text, color),
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.5f
                            )
                        }
                    }
                    is MarkdownBlock.Heading -> {
                        val headingSize = when (block.level) {
                            1 -> fontSize * 1.6f
                            2 -> fontSize * 1.4f
                            3 -> fontSize * 1.2f
                            else -> fontSize * 1.1f
                        }
                        Text(
                            text = parseInlineMarkdown(block.text, color),
                            fontSize = headingSize,
                            fontWeight = FontWeight.Bold,
                            lineHeight = headingSize * 1.4f
                        )
                    }
                    is MarkdownBlock.ListItem -> {
                        Row {
                            Text("  •  ", color = color, fontSize = fontSize)
                            Text(
                                text = parseInlineMarkdown(block.text, color),
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.5f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    is MarkdownBlock.OrderedListItem -> {
                        Row {
                            Text("  ${block.number}.  ", color = color, fontSize = fontSize)
                            Text(
                                text = parseInlineMarkdown(block.text, color),
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.5f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    is MarkdownBlock.Quote -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(modifier = Modifier.padding(8.dp)) {
                                Divider(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(IntrinsicSize.Max),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = parseInlineMarkdown(block.text, color.copy(alpha = 0.8f)),
                                    fontSize = fontSize,
                                    fontStyle = FontStyle.Italic,
                                    lineHeight = fontSize * 1.5f
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(code: String, language: String?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color(0xFF1E1E1E),
        shape = MaterialTheme.shapes.small
    ) {
        Column {
            if (!language.isNullOrBlank()) {
                Surface(
                    color = Color(0xFF2D2D2D),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = language,
                        color = Color(0xFF9CDCFE),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Text(
                text = code,
                color = Color(0xFFD4D4D4),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            )
        }
    }
}

// ========== Image Rendering ==========

@Composable
private fun MarkdownImageView(url: String, altText: String) {
    var showFullScreen by remember { mutableStateOf(false) }

    if (url.startsWith("data:image")) {
        val base64Data = url.substringAfter("base64,", "")
        if (base64Data.isNotEmpty()) {
            val bitmap = remember(base64Data) {
                try {
                    val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } catch (_: Exception) { null }
            }
            if (bitmap != null) {
                val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                androidx.compose.foundation.Image(
                    bitmap = imageBitmap,
                    contentDescription = altText.ifEmpty { "AI 生成图片" },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showFullScreen = true },
                    contentScale = ContentScale.FillWidth
                )
                // 全屏查看
                if (showFullScreen) {
                    ImageFullScreenDialog(
                        bitmap = bitmap,
                        url = null,
                        onDismiss = { showFullScreen = false }
                    )
                }
            } else {
                Text("⚠️ 图片解码失败", fontSize = 12.sp, color = Color.Red)
            }
        }
    } else {
        AsyncImage(
            model = url,
            contentDescription = altText.ifEmpty { "AI 生成图片" },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { showFullScreen = true },
            contentScale = ContentScale.FillWidth
        )
        // 全屏查看
        if (showFullScreen) {
            ImageFullScreenDialog(
                bitmap = null,
                url = url,
                onDismiss = { showFullScreen = false }
            )
        }
    }
}

/**
 * 全屏图片查看器 — 支持缩放、保存
 */
@Composable
internal fun ImageFullScreenDialog(
    bitmap: Bitmap?,
    url: String?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var isSaving by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // 图片（支持缩放平移）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(0.5f, 5f)
                            offsetX += pan.x
                            offsetY += pan.y
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                    androidx.compose.foundation.Image(
                        bitmap = imageBitmap,
                        contentDescription = "全屏图片",
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            ),
                        contentScale = ContentScale.Fit
                    )
                } else if (url != null) {
                    AsyncImage(
                        model = url,
                        contentDescription = "全屏图片",
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            ),
                        contentScale = ContentScale.Fit
                    )
                }
            }

            // 顶部操作栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, "关闭", tint = Color.White)
                }
                // 保存按钮
                IconButton(
                    onClick = {
                        if (!isSaving) {
                            isSaving = true
                            scope.launch {
                                saveImageToGallery(context, bitmap, url)
                                isSaving = false
                            }
                        }
                    },
                    enabled = !isSaving
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Default.Download, "保存到相册", tint = Color.White)
                    }
                }
            }
        }
    }
}

/**
 * 保存图片到相册
 */
internal suspend fun saveImageToGallery(context: Context, bitmap: Bitmap?, url: String?) {
    withContext(Dispatchers.IO) {
        try {
            val bmp = bitmap ?: run {
                // 从 URL 下载图片
                if (url == null) return@withContext
                val connection = URL(url).openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty("User-Agent", "AiArt/1.0")
                connection.setRequestProperty("Referer", "https://api.bltcy.ai/")
                val inputStream = connection.getInputStream()
                BitmapFactory.decodeStream(inputStream).also { inputStream.close() }
            } ?: return@withContext

            val filename = "AI_image_${System.currentTimeMillis()}.png"

            val outputStream: OutputStream? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AiArt")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                uri?.let { context.contentResolver.openOutputStream(it) }
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val file = java.io.File(dir, "AiArt/$filename")
                file.parentFile?.mkdirs()
                java.io.FileOutputStream(file)
            }

            outputStream?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            withContext(Dispatchers.Main) {
                Toast.makeText(context, "已保存到相册", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "保存失败: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

// ========== Block-level Parsing ==========

private sealed class MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock()
    data class Heading(val level: Int, val text: String) : MarkdownBlock()
    data class CodeBlock(val code: String, val language: String?) : MarkdownBlock()
    data class ListItem(val text: String) : MarkdownBlock()
    data class OrderedListItem(val number: Int, val text: String) : MarkdownBlock()
    data class Quote(val text: String) : MarkdownBlock()
    data class ImageBlock(val url: String, val altText: String) : MarkdownBlock()
}

private fun parseMarkdownBlocks(text: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = text.split("\n")
    var i = 0

    while (i < lines.size) {
        val line = lines[i]

        // Code block: ``` 
        if (line.trimStart().startsWith("```")) {
            val language = line.trimStart().removePrefix("```").trim().ifEmpty { null }
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            blocks.add(MarkdownBlock.CodeBlock(codeLines.joinToString("\n"), language))
            i++ // skip closing ```
            continue
        }

        // Image: ![alt](url) — 支持 base64 和 HTTP URL
        val imageMatch = Regex("^!\\[([^\\]]*)\\]\\(([^)]+)\\)$").find(line.trim())
        if (imageMatch != null) {
            val altText = imageMatch.groupValues[1]
            val url = imageMatch.groupValues[2]
            blocks.add(MarkdownBlock.ImageBlock(url, altText))
            i++
            continue
        }

        // Heading: # ## ### ####
        val headingMatch = Regex("^(#{1,4})\\s+(.+)").find(line)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            val text = headingMatch.groupValues[2]
            blocks.add(MarkdownBlock.Heading(level, text))
            i++
            continue
        }

        // Unordered list: - or *
        val listMatch = Regex("^\\s*[-*]\\s+(.+)").find(line)
        if (listMatch != null) {
            blocks.add(MarkdownBlock.ListItem(listMatch.groupValues[1]))
            i++
            continue
        }

        // Ordered list: 1. 2. etc
        val orderedMatch = Regex("^\\s*(\\d+)\\.\\s+(.+)").find(line)
        if (orderedMatch != null) {
            blocks.add(MarkdownBlock.OrderedListItem(
                orderedMatch.groupValues[1].toInt(),
                orderedMatch.groupValues[2]
            ))
            i++
            continue
        }

        // Blockquote: >
        if (line.trimStart().startsWith("> ")) {
            val quoteLines = mutableListOf(line.trimStart().removePrefix("> "))
            i++
            while (i < lines.size && lines[i].trimStart().startsWith("> ")) {
                quoteLines.add(lines[i].trimStart().removePrefix("> "))
                i++
            }
            blocks.add(MarkdownBlock.Quote(quoteLines.joinToString("\n")))
            continue
        }

        // Empty line — skip
        if (line.isBlank()) {
            i++
            continue
        }

        // Regular paragraph
        blocks.add(MarkdownBlock.Paragraph(line))
        i++
    }

    return blocks
}

// ========== Inline Parsing ==========

private fun parseInlineMarkdown(text: String, defaultColor: Color): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        val len = text.length

        while (i < len) {
            when {
                // Bold + Italic: ***text***
                i + 2 < len && text.substring(i, i + 3) == "***" -> {
                    val end = text.indexOf("***", i + 3)
                    if (end != -1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = defaultColor)) {
                            append(text.substring(i + 3, end))
                        }
                        i = end + 3
                    } else {
                        append(text[i])
                        i++
                    }
                }
                // Bold: **text**
                i + 1 < len && text.substring(i, i + 2) == "**" -> {
                    val end = text.indexOf("**", i + 2)
                    if (end != -1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = defaultColor)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(text[i])
                        i++
                    }
                }
                // Strikethrough: ~~text~~
                i + 1 < len && text.substring(i, i + 2) == "~~" -> {
                    val end = text.indexOf("~~", i + 2)
                    if (end != -1) {
                        withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = defaultColor)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(text[i])
                        i++
                    }
                }
                // Italic: *text* (but not **)
                text[i] == '*' && (i + 1 >= len || text[i + 1] != '*') -> {
                    val end = text.indexOf('*', i + 1)
                    if (end != -1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = defaultColor)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }
                // Inline code: `text`
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end != -1) {
                        withStyle(SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = Color(0xFFE8E8E8),
                            color = Color(0xFFD63384),
                            fontSize = 13.sp
                        )) {
                            append(" ${text.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }
                // Link: [text](url)
                text[i] == '[' -> {
                    val closeBracket = text.indexOf(']', i + 1)
                    if (closeBracket != -1 && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                        val closeParen = text.indexOf(')', closeBracket + 2)
                        if (closeParen != -1) {
                            val linkText = text.substring(i + 1, closeBracket)
                            withStyle(SpanStyle(
                                color = Color(0xFF2196F3),
                                textDecoration = TextDecoration.Underline
                            )) {
                                append(linkText)
                            }
                            i = closeParen + 1
                        } else {
                            append(text[i])
                            i++
                        }
                    } else {
                        append(text[i])
                        i++
                    }
                }
                else -> {
                    append(text[i])
                    i++
                }
            }
        }

        // Apply default color to entire text as base
        addStyle(SpanStyle(color = defaultColor), 0, length)
    }
}
