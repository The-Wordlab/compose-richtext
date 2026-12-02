package com.halilibo.richtext.markdown

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.halilibo.richtext.markdown.node.AstBlockNodeType
import com.halilibo.richtext.markdown.node.AstBlockQuote
import com.halilibo.richtext.markdown.node.AstCode
import com.halilibo.richtext.markdown.node.AstDisplayMath
import com.halilibo.richtext.markdown.node.AstDocument
import com.halilibo.richtext.markdown.node.AstFencedCodeBlock
import com.halilibo.richtext.markdown.node.AstHardLineBreak
import com.halilibo.richtext.markdown.node.AstHeading
import com.halilibo.richtext.markdown.node.AstHtmlBlock
import com.halilibo.richtext.markdown.node.AstIndentedCodeBlock
import com.halilibo.richtext.markdown.node.AstInlineMath
import com.halilibo.richtext.markdown.node.AstInlineNodeType
import com.halilibo.richtext.markdown.node.AstLinkReferenceDefinition
import com.halilibo.richtext.markdown.node.AstListItem
import com.halilibo.richtext.markdown.node.AstNode
import com.halilibo.richtext.markdown.node.AstNodeLinks
import com.halilibo.richtext.markdown.node.AstNodeType
import com.halilibo.richtext.markdown.node.AstOrderedList
import com.halilibo.richtext.markdown.node.AstParagraph
import com.halilibo.richtext.markdown.node.AstSoftLineBreak
import com.halilibo.richtext.markdown.node.AstTableBody
import com.halilibo.richtext.markdown.node.AstTableCell
import com.halilibo.richtext.markdown.node.AstTableHeader
import com.halilibo.richtext.markdown.node.AstTableRoot
import com.halilibo.richtext.markdown.node.AstTableRow
import com.halilibo.richtext.markdown.node.AstText
import com.halilibo.richtext.markdown.node.AstThematicBreak
import com.halilibo.richtext.markdown.node.AstUnorderedList
import com.halilibo.richtext.ui.BlockQuote
import com.halilibo.richtext.ui.CodeBlock
import com.halilibo.richtext.ui.FormattedList
import com.halilibo.richtext.ui.Heading
import com.halilibo.richtext.ui.HorizontalRule
import com.halilibo.richtext.ui.ListType.Ordered
import com.halilibo.richtext.ui.ListType.Unordered
import com.halilibo.richtext.ui.LocalRichTextFadeIn
import com.halilibo.richtext.ui.LocalRichTextTailOffset
import com.halilibo.richtext.ui.RichTextScope
import com.halilibo.richtext.ui.string.InlineContent
import com.halilibo.richtext.ui.string.Text
import com.halilibo.richtext.ui.string.richTextString

/**
 * A composable that renders Markdown content pointed by [astNode] into this [RichTextScope].
 * Designed to be a building block that should be wrapped with a specific parser.
 *
 * @param astNode Root node of Markdown tree. This can be obtained via a parser.
 * @param astBlockNodeComposer An interceptor to take control of composing any block type node's
 * rendering. Use it to render images, html text, tables with your own components.
 */
@Composable
public fun RichTextScope.BasicMarkdown(
  astNode: AstNode,
  astBlockNodeComposer: AstBlockNodeComposer? = null
) {
  RecursiveRenderMarkdownAst(astNode, astBlockNodeComposer)
}

/**
 * An interface used to intercept block type AstNode rendering logic to inject custom composables
 * for nodes that satisfy [predicate].
 */
public interface AstBlockNodeComposer {

  /**
   * Returns true if [Compose] function would handle this [astBlockNodeType].
   */
  public fun predicate(astBlockNodeType: AstBlockNodeType): Boolean

  /**
   * A composable that's responsible for composing the given [astNode] if its [AstNode.type]
   * returned true from [predicate]. This composable should also decide when and where to render
   * its children, then call [visitChildren] with a reference to which node's children to visit.
   * This is not an enforced behavior but unknowingly failing to do so can cause loss of
   * information during rendering.
   */
  @Composable
  public fun RichTextScope.Compose(
    astNode: AstNode,
    visitChildren: @Composable (AstNode) -> Unit
  )
}

/**
 * When parsed, markdown content or any other rich text can be represented as a tree.
 * The default markdown parser that is used in this project `common-markdown` also
 * utilizes the said approach. Although there are ways to iteratively traverse a tree,
 * it is more readable and compose-friendly to do it recursively.
 *
 * This function basically receives a node from the tree, root or any node, and then
 * recursively travels along the nodes while spitting out or wrapping composables around
 * the content. RichText API is highly compatible with this method.
 *
 * However, there are multiple assumptions to increase predictability. Despite the fact
 * that every [AstNode] can have another [AstNode] as a child, it should not be that
 * generic in Markdown content. For example, a Text node must not have any other children.
 * That's why this function does not have 100% coverage for all [AstNode] types.
 *
 * Heading, Paragraph are considered to be main text containers. Their content is regarded
 * as one block and children traversal happens separately.
 *
 * FormattedList, OrderedList are also content blocks. Their children are filtered before
 * being traversed. Only ListItems are accepted as valid children for these blocks.
 *
 * For now, only tables are rendered from CustomBlock or CustomNode.
 *
 * @param astNode Root node to start rendering.
 */
@Composable
internal fun RichTextScope.RecursiveRenderMarkdownAst(
  astNode: AstNode?,
  astNodeComposer: AstBlockNodeComposer?
) {
  astNode ?: return

  if (astNodeComposer != null &&
    astNode.type is AstBlockNodeType &&
    astNodeComposer.predicate(astNode.type)
  ) {
    with(astNodeComposer) {
      Compose(astNode) {
        renderChildren(it, astNodeComposer)
      }
    }
  } else {
    with(DefaultAstNodeComposer) {
      Compose(
        astNode = astNode,
        visitChildren = {
          renderChildren(it, astNodeComposer)
        }
      )
    }
  }
}

private val DefaultAstNodeComposer = object : AstBlockNodeComposer {
  override fun predicate(astBlockNodeType: AstBlockNodeType): Boolean = true

  @Composable
  override fun RichTextScope.Compose(
    astNode: AstNode,
    visitChildren: @Composable (AstNode) -> Unit
  ) {
    when (val astNodeType = astNode.type) {
      is AstDocument -> visitChildren(astNode)
      is AstBlockQuote -> {
        BlockQuote {
          visitChildren(astNode)
        }
      }

      is AstUnorderedList -> {
        FormattedList(
          listType = Unordered,
          items = listEntries(astNode.filterChildrenType<AstListItem>().toList())
        ) { entry ->
          // if this list item has no child, it should at least emit a single pixel layout.
          if (entry.node.links.firstChild == null) {
            BasicText("")
          } else {
            ProvideTailOffset(entry.tailOffset) { visitChildren(entry.node) }
          }
        }
      }

      is AstOrderedList -> {
        FormattedList(
          listType = Ordered,
          items = listEntries(astNode.childrenSequence().toList()),
          startIndex = astNodeType.startNumber - 1,
        ) { entry ->
          // if this list item has no child, it should at least emit a single pixel layout.
          if (entry.node.links.firstChild == null) {
            BasicText("")
          } else {
            ProvideTailOffset(entry.tailOffset) { visitChildren(entry.node) }
          }
        }
      }

      is AstThematicBreak -> {
        HorizontalRule()
      }

      is AstHeading -> {
        Heading(level = astNodeType.level) {
          MarkdownRichText(astNode, Modifier.semantics { heading() })
        }
      }

      is AstIndentedCodeBlock -> {
        CodeBlock(text = astNodeType.literal.trim())
      }

      is AstFencedCodeBlock -> {
        CodeBlock(text = astNodeType.literal.trim())
      }

      is AstHtmlBlock -> {
        Text(text = richTextString {
          appendInlineContent(content = InlineContent {
            HtmlBlock(astNodeType.literal)
          })
        })
      }

      is AstDisplayMath -> {
        DisplayMathContent(latex = astNodeType.literal)
      }

      is AstLinkReferenceDefinition -> {
        // TODO(halilozercan)
        /* no-op */
      }

      is AstParagraph -> {
        MarkdownParagraph(astNode)
      }

      is AstTableRoot -> {
        RenderTable(astNode)
      }
      // This should almost never happen. All the possible text
      // nodes must be under either Heading, Paragraph or CustomNode
      // In any case, we should include it here to prevent any
      // non-rendered text problems.
      is AstText -> {
        // TODO(halilozercan) use multiplatform compatible stderr logging
        println("Unexpected raw text while traversing the Abstract Syntax Tree.")
        Text(richTextString { append(astNodeType.literal) })
      }

      is AstListItem -> {
        println("MarkdownRichText: Unexpected AstListItem while traversing the Abstract Syntax Tree.")
      }

      is AstInlineNodeType -> {
        // ignore
        println("MarkdownRichText: Unexpected AstInlineNodeType $astNodeType while traversing the Abstract Syntax Tree.")
      }

      AstTableBody,
      AstTableHeader,
      AstTableRow,
      is AstTableCell -> {
        println("MarkdownRichText: Unexpected Table node while traversing the Abstract Syntax Tree.")
      }
    }.let {}
  }
}

/**
 * Renders `$$…$$` written inside a paragraph as its own block. As an inline placeholder it could not
 * grow its line past a fixed `lineHeight`, so it was drawn over the neighbouring lines.
 */
@Composable
private fun RichTextScope.MarkdownParagraph(paragraph: AstNode) {
  val parts = remember(paragraph) { paragraph.splitAtDisplayMath() }
  if (parts == null) {
    MarkdownRichText(paragraph)
    return
  }
  val offsets = tailOffsetsOfParts(parts.map { it.nodes })
  parts.forEachIndexed { index, part ->
    ProvideTailOffset(offsets?.get(index)) {
      when (part) {
        is ParagraphPart.Math -> DisplayMathContent(latex = part.math.literal)
        is ParagraphPart.Inline -> MarkdownRichText(part.nodes)
      }
    }
  }
}

private sealed interface ParagraphPart {
  val nodes: List<AstNode>

  class Inline(override val nodes: List<AstNode>) : ParagraphPart

  class Math(val node: AstNode) : ParagraphPart {
    val math: AstInlineMath get() = node.type as AstInlineMath
    override val nodes: List<AstNode> get() = listOf(node)
  }
}

private fun AstNode.splitAtDisplayMath(): List<ParagraphPart>? =
  if (containsDisplayMath()) childrenSequence().toList().splitAtDisplayMath() else null

private fun List<AstNode>.splitAtDisplayMath(): List<ParagraphPart> {
  val parts = mutableListOf<ParagraphPart>()
  val run = mutableListOf<AstNode>()
  fun flushRun() {
    val trimmed = run.dropWhile { it.isBlankInline() }.dropLastWhile { it.isBlankInline() }
    if (trimmed.isNotEmpty()) parts += ParagraphPart.Inline(trimmed)
    run.clear()
  }
  for (node in this) {
    for (part in node.split()) {
      when (part) {
        is ParagraphPart.Inline -> run += part.nodes
        is ParagraphPart.Math -> {
          flushRun()
          parts += part
        }
      }
    }
  }
  flushRun()
  return parts
}

// A formula nested in formatting (`**…$$x$$…**`) splits the formatting too: the text on each side keeps
// it through a detached copy, so the parsed tree itself is never relinked.
private fun AstNode.split(): List<ParagraphPart> = when {
  isDisplayMath() -> listOf(ParagraphPart.Math(this))
  !containsDisplayMath() -> listOf(ParagraphPart.Inline(listOf(this)))
  else -> childrenSequence().toList().splitAtDisplayMath().map { part ->
    when (part) {
      is ParagraphPart.Math -> part
      is ParagraphPart.Inline -> ParagraphPart.Inline(listOf(detachedCopy(type, part.nodes)))
    }
  }
}

private fun AstNode.containsDisplayMath(): Boolean =
  isDisplayMath() || childrenSequence().any { it.containsDisplayMath() }

private fun detachedCopy(type: AstNodeType, children: List<AstNode>): AstNode {
  val copy = AstNode(type, AstNodeLinks())
  val copiedChildren = children.map { detachedCopy(it.type, it.childrenSequence().toList()) }
  copiedChildren.forEachIndexed { index, child ->
    child.links.parent = copy
    child.links.previous = copiedChildren.getOrNull(index - 1)
    child.links.next = copiedChildren.getOrNull(index + 1)
  }
  copy.links.firstChild = copiedChildren.firstOrNull()
  copy.links.lastChild = copiedChildren.lastOrNull()
  return copy
}

private fun AstNode.isDisplayMath(): Boolean = (type as? AstInlineMath)?.displayMode == true

private fun AstNode.isBlankInline(): Boolean = when (val nodeType = type) {
  is AstSoftLineBreak, is AstHardLineBreak -> true
  is AstText -> nodeType.literal.isBlank()
  else -> false
}

@Composable
private fun tailOffsetsOfParts(parts: List<List<AstNode>>): IntArray? {
  if (LocalRichTextFadeIn.current == null) return null
  var following = LocalRichTextTailOffset.current
  val offsets = IntArray(parts.size)
  for (index in parts.indices.reversed()) {
    offsets[index] = following
    following += parts[index].sumOf { it.renderedTextLength() }
  }
  return offsets
}

/**
 * Visit and render children from first to last.
 *
 * @param node Root ASTNode whose children will be visited.
 */
@Composable
internal fun RichTextScope.renderChildren(
  node: AstNode?,
  astNodeComposer: AstBlockNodeComposer?
) {
  node ?: return
  if (LocalRichTextFadeIn.current == null) {
    node.childrenSequence().forEach {
      RecursiveRenderMarkdownAst(astNode = it, astNodeComposer = astNodeComposer)
    }
    return
  }
  val children = node.childrenSequence().toList()
  val offsets = tailOffsetsOrNull(children)
  children.forEachIndexed { index, child ->
    ProvideTailOffset(offsets?.get(index)) {
      RecursiveRenderMarkdownAst(astNode = child, astNodeComposer = astNodeComposer)
    }
  }
}

/**
 * The characters that follow each of [nodes], for the fade to ramp across. Null when no fade is
 * set, which is the common case and skips the bookkeeping entirely.
 */
@Composable
internal fun tailOffsetsOrNull(nodes: List<AstNode>): IntArray? {
  if (LocalRichTextFadeIn.current == null) return null
  var following = LocalRichTextTailOffset.current
  val offsets = IntArray(nodes.size)
  for (index in nodes.indices.reversed()) {
    offsets[index] = following
    following += nodes[index].renderedTextLength()
  }
  return offsets
}

internal fun IntArray?.tailOffsetOf(nodes: List<AstNode>, node: AstNode): Int? {
  val offsets = this ?: return null
  val index = nodes.indexOfFirst { it === node }
  return if (index < 0) null else offsets[index]
}

@Composable
internal fun ProvideTailOffset(tailOffset: Int?, content: @Composable () -> Unit) {
  if (tailOffset == null) {
    content()
  } else {
    CompositionLocalProvider(LocalRichTextTailOffset provides tailOffset, content = content)
  }
}

/**
 * A list renders its items through [FormattedList] rather than the recursive walk, so each item
 * has to carry its own distance from the end or every item's tail fades as if it were the newest.
 */
@Composable
private fun listEntries(items: List<AstNode>): List<ListEntry> {
  val offsets = tailOffsetsOrNull(items)
  return items.mapIndexed { index, node -> ListEntry(node, offsets?.get(index)) }
}

private class ListEntry(val node: AstNode, val tailOffset: Int?)

/**
 * How many characters this subtree contributes to the rendered output. Decorations a renderer adds
 * on its own — list bullets, block quote bars — are not counted, so this is close rather than exact.
 */
internal fun AstNode.renderedTextLength(): Int {
  var length = when (val nodeType = type) {
    is AstText -> nodeType.literal.length
    is AstCode -> nodeType.literal.length
    is AstFencedCodeBlock -> nodeType.literal.trim().length
    is AstIndentedCodeBlock -> nodeType.literal.trim().length
    is AstHtmlBlock -> nodeType.literal.length
    is AstDisplayMath -> nodeType.literal.length
    // Whichever parser produced it, an inline formula is one placeholder character in the paragraph's text,
    // and one split out as a block counts like a standalone display formula.
    is AstInlineMath -> return if (nodeType.displayMode) nodeType.literal.length else 1
    is AstSoftLineBreak, is AstHardLineBreak -> 1
    else -> 0
  }
  childrenSequence().forEach { length += it.renderedTextLength() }
  return length
}
