package net.chesscam.android.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import net.chesscam.android.R

/** An answer is paragraphs, numbered steps, bullet points and pictures, in order */
private sealed interface Block {
    class Paragraph(@StringRes val text: Int) : Block
    class Steps(@StringRes vararg val items: Int) : Block
    class Bullets(@StringRes vararg val items: Int) : Block
    data object CameraPicture : Block
}

private class Question(@StringRes val title: Int, vararg val answer: Block)

private class Section(@StringRes val title: Int, vararg val questions: Question)

/** The web app's FAQ (src/components/faq/faq.tsx), in its order. app_faq_ answers are this app's own. */
private val SECTIONS = listOf(
    Section(
        R.string.faq_sections_gettingStarted,
        Question(R.string.faq_videos_question, Block.Paragraph(R.string.app_faq_videos)),
        Question(R.string.faq_stand_question, Block.Paragraph(R.string.faq_stand_answer)),
        Question(
            R.string.faq_camera_question,
            Block.Bullets(
                R.string.faq_camera_step1,
                R.string.faq_camera_step2,
                R.string.faq_camera_step3,
                R.string.app_faq_cameraFound,
                R.string.app_faq_cameraSwitch
            ),
            Block.CameraPicture
        ),
        Question(R.string.faq_power_question, Block.Paragraph(R.string.faq_power_answer))
    ),
    Section(
        R.string.faq_sections_modes,
        Question(
            R.string.faq_record_question,
            Block.Steps(R.string.app_faq_recordOpen, R.string.faq_record_step2, R.string.app_faq_recordStart),
            Block.Paragraph(R.string.app_faq_recordReset)
        ),
        Question(
            R.string.faq_upload_question,
            Block.Steps(R.string.app_faq_uploadOpen, R.string.app_faq_uploadChoose, R.string.app_faq_uploadStart),
            Block.Paragraph(R.string.faq_upload_speed),
            Block.Paragraph(R.string.app_faq_uploadSeek),
            Block.Paragraph(R.string.app_faq_uploadEval)
        ),
        Question(
            R.string.faq_play_question,
            Block.Steps(
                R.string.faq_play_step1,
                R.string.app_faq_playOpen,
                R.string.faq_play_step3,
                R.string.faq_play_step4,
                R.string.app_faq_playStart
            ),
            Block.Paragraph(R.string.faq_play_moves),
            Block.Paragraph(R.string.faq_play_limits)
        ),
        Question(
            R.string.faq_broadcast_question,
            Block.Steps(
                R.string.faq_broadcast_step1,
                R.string.app_faq_broadcastOpen,
                R.string.faq_broadcast_step3,
                R.string.faq_broadcast_step4,
                R.string.faq_broadcast_step5,
                R.string.faq_broadcast_timeControl,
                R.string.app_faq_broadcastStart
            ),
            Block.Paragraph(R.string.faq_broadcast_moves)
        )
    ),
    Section(
        R.string.faq_sections_detection,
        Question(
            R.string.faq_position_question,
            Block.Paragraph(R.string.faq_position_intro),
            Block.Bullets(R.string.faq_position_standard, R.string.faq_position_white, R.string.faq_position_black),
            Block.Paragraph(R.string.faq_position_check)
        ),
        Question(R.string.faq_moving_question, Block.Paragraph(R.string.faq_moving_answer)),
        Question(R.string.faq_illegal_question, Block.Paragraph(R.string.faq_illegal_answer)),
        Question(R.string.faq_variants_question, Block.Paragraph(R.string.faq_variants_answer))
    ),
    Section(
        R.string.faq_sections_saving,
        Question(
            R.string.faq_save_question,
            Block.Paragraph(R.string.faq_save_answer),
            Block.Paragraph(R.string.app_faq_saveShare)
        ),
        Question(
            R.string.faq_export_question,
            Block.Paragraph(R.string.app_faq_exportIntro),
            Block.Bullets(R.string.app_faq_exportOpen, R.string.app_faq_exportStudy)
        )
    ),
    Section(
        R.string.faq_sections_about,
        Question(R.string.faq_offline_question, Block.Paragraph(R.string.app_faq_offline)),
        Question(R.string.faq_privacy_question, Block.Paragraph(R.string.faq_privacy_answer)),
        Question(R.string.faq_openSource_question, Block.Paragraph(R.string.faq_openSource_answer)),
        Question(R.string.faq_licences_question, Block.Paragraph(R.string.faq_licences_answer)),
        Question(
            R.string.faq_contact_question,
            Block.Paragraph(R.string.faq_contact_answer),
            Block.Paragraph(R.string.faq_contact_happy)
        )
    )
)

private const val MODEL = "https://huggingface.co/PBatch23888/chesscam-mobilenetv4"

/** Where each tag in the answers links to. The other tag is <b>. */
internal val FAQ_LINKS = mapOf(
    "videos" to "https://www.youtube.com/playlist?list=PLZyXLojfJ2OU",
    "stand" to "https://www.amazon.co.uk/dp/B07NVBXYPJ",
    "github" to "https://github.com/Pbatch/ChessCamAndroid",
    "chessqueries" to "https://github.com/JSeytre/chessqueries",
    "hf" to MODEL,
    "license" to "$MODEL/blob/main/LICENSE",
    "notice" to "$MODEL/blob/main/NOTICE",
    "lichess" to "https://lichess.org/@/BlindfoldBlunderer"
)

private val TAGGED = Regex("""<(\w+)>(.*?)</\1>""")
private val LINK_STYLE = TextLinkStyles(SpanStyle(Color(0xFF6EDFF6), textDecoration = TextDecoration.Underline))

/** Turns an answer's tags, which aren't nested, into bold text and links */
internal fun faqText(text: String): AnnotatedString = buildAnnotatedString {
    var end = 0
    for (match in TAGGED.findAll(text)) {
        append(text.substring(end, match.range.first))
        end = match.range.last + 1
        val (tag, inside) = match.destructured
        val url = FAQ_LINKS[tag]
        val pushed = if (url == null) {
            pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
        } else {
            pushLink(LinkAnnotation.Url(url, LINK_STYLE))
        }
        append(inside)
        pop(pushed)
    }
    append(text.substring(end))
}

/** Opens the FAQ over the screen it's on, so reading it leaves the game, the camera and a loaded video as they are */
@Composable
fun FaqButton(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open = true }, modifier) { Text(stringResource(R.string.account_help)) }
    if (open) FaqDialog(onClose = { open = false })
}

@Composable
private fun FaqDialog(onClose: () -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
        Modifier.padding(8.dp).widthIn(max = 960.dp).fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.faq_title),
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(onClose) { Text(stringResource(R.string.common_close)) }
            }
            HorizontalDivider()
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                for (section in SECTIONS) {
                    Text(
                        stringResource(section.title),
                        Modifier.padding(top = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Light
                    )
                    for (question in section.questions) QuestionCard(question)
                }
            }
        }
    }
}

/** A question, which opens to show its answer */
@Composable
private fun QuestionCard(question: Question) {
    var open by rememberSaveable { mutableStateOf(false) }
    val color = if (open) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(16.dp, 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Triangle(open, color)
                Text(
                    stringResource(question.title),
                    color = color,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            if (open) {
                // In line with the question's text, past the triangle
                Column(
                    Modifier.padding(start = 38.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) { for (block in question.answer) Answer(block) }
            }
        }
    }
}

/** Points at the question, or down when it's open */
@Composable
private fun Triangle(open: Boolean, color: Color) {
    val closed = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 180f else 0f
    Canvas(Modifier.size(10.dp).rotate(if (open) 90f else closed)) {
        val path = Path().apply {
            lineTo(size.width, size.height / 2)
            lineTo(0f, size.height)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
private fun Answer(block: Block) {
    when (block) {
        is Block.Paragraph -> AnswerText(block.text)

        is Block.Steps -> Items(block.items) { "${it + 1}." }

        is Block.Bullets -> Items(block.items) { "•" }

        Block.CameraPicture -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(
                painterResource(R.drawable.faq_full_zoom),
                stringResource(R.string.faq_camera_fullZoom),
                Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp)),
                contentScale = ContentScale.FillWidth
            )
            Text(stringResource(R.string.faq_camera_fullZoomCaption), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Items(items: IntArray, marker: (Int) -> String) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    items.forEachIndexed { i, item ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(marker(i), style = MaterialTheme.typography.bodyMedium)
            AnswerText(item)
        }
    }
}

@Composable
private fun AnswerText(@StringRes text: Int) =
    Text(faqText(stringResource(text)), style = MaterialTheme.typography.bodyMedium)
