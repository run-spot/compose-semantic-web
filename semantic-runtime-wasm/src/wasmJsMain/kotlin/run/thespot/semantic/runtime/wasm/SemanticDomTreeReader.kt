package run.thespot.semantic.runtime.wasm

import org.w3c.dom.Element
import org.w3c.dom.Node
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SemanticId

/**
 * Reads an existing `#semantic-root` DOM subtree back into an [HtmlSemanticNode] tree so hydration
 * can diff the browser's SSG markup against the live Compose semantics tree.
 */
object SemanticDomTreeReader {
    private val tagsByHtmlName: Map<String, HtmlTag> =
        HtmlTag.entries.associateBy { it.htmlName }

    /**
     * Reads [root]'s children into a transparent [HtmlSemanticNode] root carrying
     * [SemanticId.ROOT_ID].
     *
     * Elements without a `data-cmp-id` attribute or with a tag outside [HtmlTag] are skipped with
     * their children spliced into the current parent. Whitespace-only text nodes (such as SSG
     * indentation) are ignored, and non-blank text nodes are trimmed.
     */
    fun read(root: Element): HtmlSemanticNode {
        val result = HtmlSemanticNode(spec = null, id = SemanticId.ROOT_ID)
        readChildrenInto(root, result.children)
        return result
    }

    private fun readChildrenInto(parent: Element, target: MutableList<HtmlSemanticNode>) {
        val childNodes = parent.childNodes
        for (i in 0 until childNodes.length) {
            val child = childNodes.item(i) ?: continue
            when (child.nodeType) {
                Node.TEXT_NODE -> {
                    val trimmed = child.nodeValue?.trim()
                    if (!trimmed.isNullOrEmpty()) {
                        target.add(HtmlSemanticNode(spec = null, text = trimmed))
                    }
                }

                Node.ELEMENT_NODE -> {
                    val element = child as Element
                    val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() }
                    val tag = tagsByHtmlName[element.tagName.lowercase()]
                    if (id == null || tag == null) {
                        readChildrenInto(element, target)
                        continue
                    }

                    val spec = readSpec(element, tag)
                    val node = HtmlSemanticNode(spec = spec, id = id)
                    readChildrenInto(element, node.children)
                    target.add(node)
                }
            }
        }
    }

    private fun readSpec(element: Element, tag: HtmlTag): HtmlSemanticSpec {
        var href: String? = null
        var src: String? = null
        var alt: String? = null
        var role: String? = null
        var ariaLabel: String? = null
        var extraAttributes: MutableMap<String, String>? = null

        val attrs = element.attributes
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i) ?: continue
            val name = attr.name
            val value = attr.value
            when (name.lowercase()) {
                "data-cmp-id" -> Unit
                "href" -> href = value
                "src" -> src = value
                "alt" -> alt = value
                "role" -> role = value
                "aria-label" -> ariaLabel = value
                else -> {
                    val map = extraAttributes ?: LinkedHashMap<String, String>().also { extraAttributes = it }
                    map[name] = value
                }
            }
        }

        return HtmlSemanticSpec(
            tag = tag,
            href = href,
            src = src,
            alt = alt,
            role = role,
            ariaLabel = ariaLabel,
            attributes = extraAttributes ?: emptyMap(),
        )
    }
}
