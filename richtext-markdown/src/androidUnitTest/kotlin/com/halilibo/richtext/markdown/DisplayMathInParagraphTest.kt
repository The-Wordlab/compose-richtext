package com.halilibo.richtext.markdown

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.halilibo.richtext.markdown.node.AstDocument
import com.halilibo.richtext.markdown.node.AstInlineMath
import com.halilibo.richtext.markdown.node.AstListItem
import com.halilibo.richtext.markdown.node.AstNode
import com.halilibo.richtext.markdown.node.AstNodeLinks
import com.halilibo.richtext.markdown.node.AstNodeType
import com.halilibo.richtext.markdown.node.AstOrderedList
import com.halilibo.richtext.markdown.node.AstParagraph
import com.halilibo.richtext.markdown.node.AstSoftLineBreak
import com.halilibo.richtext.markdown.node.AstStrongEmphasis
import com.halilibo.richtext.markdown.node.AstText
import com.halilibo.richtext.ui.BasicRichText
import com.halilibo.richtext.ui.LocalRichTextFadeIn
import com.halilibo.richtext.ui.RichTextFadeIn
import com.halilibo.richtext.ui.RichTextThemeProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DisplayMathInParagraphTest {
  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `display math inside a list item paragraph sits between its surrounding lines`() {
    assertFormulaDoesNotOverlapText(inListItem = true, fadeIn = null)
  }

  @Test
  fun `display math inside a top level paragraph sits between its surrounding lines`() {
    assertFormulaDoesNotOverlapText(inListItem = false, fadeIn = null)
  }

  @Test
  fun `display math inside a revealing list item sits between its surrounding lines`() {
    assertFormulaDoesNotOverlapText(inListItem = true, fadeIn = RichTextFadeIn(characters = 36, minAlpha = 0.05f))
  }

  @Test
  fun `display math nested in bold sits between its surrounding lines and keeps the bold`() {
    assertFormulaDoesNotOverlapText(inListItem = false, fadeIn = null, inStrongEmphasis = true)
  }

  @Test
  fun `an inline formula counts the same with or without its parser's text children`() {
    val withChildren = node(AstInlineMath("x^2", displayMode = false), node(AstText("x^2")))
    val withoutChildren = node(AstInlineMath("x^2", displayMode = false))
    val displayWithChildren = node(AstInlineMath(LATEX, displayMode = true), node(AstText(LATEX)))
    val displayWithoutChildren = node(AstInlineMath(LATEX, displayMode = true))

    assertEquals(withoutChildren.renderedTextLength(), withChildren.renderedTextLength())
    assertEquals(displayWithoutChildren.renderedTextLength(), displayWithChildren.renderedTextLength())
  }

  private fun assertFormulaDoesNotOverlapText(
    inListItem: Boolean,
    fadeIn: RichTextFadeIn?,
    inStrongEmphasis: Boolean = false,
  ) {
    val cache = RaTeXBitmapCache().apply {
      val bitmap = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
      put(LATEX, true, 18f, Color.Black.toArgb(), BitmapResult(bitmap, IntSize(120, 60)))
    }
    val inlines = arrayOf(
      node(AstText("Write the quadratic formula")),
      node(AstSoftLineBreak),
      node(AstInlineMath(LATEX, displayMode = true)),
      node(AstSoftLineBreak),
      node(AstText("then substitute the values.")),
    )
    val paragraph = if (inStrongEmphasis) {
      node(AstParagraph, node(AstStrongEmphasis("**"), *inlines))
    } else {
      node(AstParagraph, *inlines)
    }
    val document = if (inListItem) {
      node(AstDocument, node(AstOrderedList(startNumber = 1, delimiter = '.'), node(AstListItem, paragraph)))
    } else {
      node(AstDocument, paragraph)
    }
    composeRule.setContent {
      CompositionLocalProvider(
        LocalRaTeXBitmapCache provides cache,
        LocalRichTextFadeIn provides fadeIn,
        LocalDensity provides Density(1f),
      ) {
        RichTextThemeProvider(textStyleProvider = { TextStyle(fontSize = 16.sp, lineHeight = 24.sp) }) {
          BasicRichText(Modifier.width(300.dp)) {
            BasicMarkdown(document)
          }
        }
      }
    }

    val formula = SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)
    composeRule.waitUntil(5_000) {
      composeRule.onAllNodes(formula, useUnmergedTree = true).fetchSemanticsNodes().size == 1
    }
    val formulaBounds = composeRule.onNode(formula, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val before = composeRule.onNodeWithText("Write the quadratic", substring = true).fetchSemanticsNode().boundsInRoot
    val after = composeRule.onNodeWithText("then substitute", substring = true).fetchSemanticsNode().boundsInRoot
    val report = "text before $before, formula $formulaBounds, text after $after"
    assertTrue(report, formulaBounds.height >= 60f)
    assertTrue(report, before.bottom <= formulaBounds.top)
    assertTrue(report, after.top >= formulaBounds.bottom)
    if (inStrongEmphasis) {
      val bold = SemanticsMatcher("bold text") { semantics ->
        val texts = if (SemanticsProperties.Text in semantics.config) semantics.config[SemanticsProperties.Text] else emptyList()
        texts.any { text -> text.spanStyles.any { span -> span.item.fontWeight == FontWeight.Bold } }
      }
      assertEquals(2, composeRule.onAllNodes(bold, useUnmergedTree = true).fetchSemanticsNodes().size)
    }
  }

  private fun node(type: AstNodeType, vararg children: AstNode): AstNode {
    val parent = AstNode(type, AstNodeLinks())
    children.forEachIndexed { index, child ->
      child.links.parent = parent
      child.links.previous = children.getOrNull(index - 1)
      child.links.next = children.getOrNull(index + 1)
    }
    parent.links.firstChild = children.firstOrNull()
    parent.links.lastChild = children.lastOrNull()
    return parent
  }

  private companion object {
    const val LATEX = "x = \\frac{-b \\pm \\sqrt{b^2-4ac}}{2a}"
  }
}
