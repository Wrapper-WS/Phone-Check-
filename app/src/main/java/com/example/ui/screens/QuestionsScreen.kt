package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.QuestionAnswers
import com.example.ui.components.PhoneCheckScaffold
import com.example.ui.components.RoundBackButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TrackNavy

private data class DiagnosticQuestion(
    val promptRes: Int,
    val optionResList: List<Int>,
)

private val DIAGNOSTIC_QUESTIONS = listOf(
    DiagnosticQuestion(
        promptRes = R.string.q1_prompt,
        optionResList = listOf(R.string.q1_a1, R.string.q1_a2, R.string.q1_a3, R.string.q1_a4),
    ),
    DiagnosticQuestion(
        promptRes = R.string.q2_prompt,
        optionResList = listOf(R.string.q2_a1, R.string.q2_a2, R.string.q2_a3, R.string.q2_a4),
    ),
    DiagnosticQuestion(
        promptRes = R.string.q3_prompt,
        optionResList = listOf(R.string.q3_a1, R.string.q3_a2, R.string.q3_a3),
    ),
    DiagnosticQuestion(
        promptRes = R.string.q4_prompt,
        optionResList = listOf(R.string.q4_a1, R.string.q4_a2, R.string.q4_a3),
    ),
)

@Composable
fun QuestionsScreen(
    questionIndex: Int,
    answers: QuestionAnswers,
    onSelectAnswer: (questionIndex: Int, answer: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeIndex = questionIndex.coerceIn(0, DIAGNOSTIC_QUESTIONS.lastIndex)
    val totalQuestions = DIAGNOSTIC_QUESTIONS.size

    PhoneCheckScaffold(modifier = modifier) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val horizontalPad = if (maxWidth < 340.dp) 16.dp else 24.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundBackButton(
                            contentDescriptionText = stringResource(R.string.questions_back_cd),
                            onClick = onBack,
                            testTag = "questions_back_button",
                        )

                        QuestionProgressDots(
                            currentIndex = safeIndex,
                            totalCount = totalQuestions,
                            modifier = Modifier.testTag("questions_progress_dots"),
                        )

                        Text(
                            text = stringResource(
                                R.string.questions_step_label,
                                safeIndex + 1,
                                totalQuestions,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                        )
                    }

                    Spacer(modifier = Modifier.height(28.dp))

                    AnimatedContent(
                        targetState = safeIndex,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(220)) togetherWith
                                fadeOut(animationSpec = tween(160))
                        },
                        label = "question_transition",
                    ) { index ->
                        val question = DIAGNOSTIC_QUESTIONS[index]
                        val currentSelection = answers.answerAt(index)

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(question.promptRes),
                                style = MaterialTheme.typography.headlineLarge,
                                color = TextPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("question_prompt"),
                            )

                            Spacer(modifier = Modifier.height(26.dp))

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                question.optionResList.forEachIndexed { optionIdx, optionRes ->
                                    val answerLabel = stringResource(optionRes)
                                    QuestionOptionCard(
                                        label = answerLabel,
                                        selected = currentSelection == answerLabel,
                                        onClick = { onSelectAnswer(index, answerLabel) },
                                        testTag = "question_option_${index}_${optionIdx}",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestionProgressDots(
    currentIndex: Int,
    totalCount: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until totalCount) {
            val isCurrent = i == currentIndex
            val isPast = i < currentIndex
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .width(if (isCurrent) 24.dp else 8.dp)
                    .clip(CircleShape)
                    .background(
                        color = when {
                            isCurrent -> TealPrimary
                            isPast -> TealPrimary.copy(alpha = 0.55f)
                            else -> TrackNavy
                        },
                    ),
            )
        }
    }
}

@Composable
private fun QuestionOptionCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val shape = RoundedCornerShape(20.dp)
    val interactionSource = remember { MutableInteractionSource() }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = TealPrimary),
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(testTag),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) CardSurface.copy(alpha = 0.95f) else CardSurface,
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) TealPrimary else BorderSlate,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (selected) TealPrimary else TextPrimary,
            )
        }
    }
}
