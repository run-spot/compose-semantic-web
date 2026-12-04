package run.thespot.semantic.runtime.wasm

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.Node
import run.thespot.semantic.core.HtmlAttributePolicy
import run.thespot.semantic.core.HtmlSemanticAttributes
import run.thespot.semantic.core.HtmlSemanticDomChild
import run.thespot.semantic.core.HtmlSemanticDomModel
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SemanticDomOperation
import run.thespot.semantic.core.SemanticId

/**
 * Applies [SemanticDomOperation] patches to the live browser DOM inside [root] using strict DOM
 * node APIs only (`createElement`, `createTextNode`, `setAttribute`, `removeAttribute`).
 *
 * Raw HTML sinks (`innerHTML`, `outerHTML`, `insertAdjacentHTML`) are never used, and every
 * attribute written to the DOM passes through [HtmlAttributePolicy].
 */
class SemanticDomPatcher(
    private val document: Document,
    private val root: Element,
) {
    /**
     * Applies [operations] in order, updating [index] in place as elements are inserted, replaced,
     * or removed.
     *
     * Each [SemanticDomOperation.InsertChild] inserts one node (element shell or text node) because
     * `SemanticDomDiff` emits descendant `InsertChild` operations in pre-order.
     */
    fun apply(
        operations: List<SemanticDomOperation>,
        index: MutableMap<String, Element>,
    ) {
        for (op in operations) {
            when (op) {
                is SemanticDomOperation.InsertChild -> {
                    val parent = resolveContainer(op.parentId, index) ?: continue
                    val domNode: Node = when (val child = op.child) {
                        is HtmlSemanticDomChild.Text -> document.createTextNode(child.value)
                        is HtmlSemanticDomChild.Element -> {
                            val element = createElementShell(child.node)
                            if (child.node.id.isNotEmpty()) {
                                index[child.node.id] = element
                            }
                            element
                        }
                    }
                    insertAt(parent, op.index, domNode)
                }

                is SemanticDomOperation.RemoveChild -> {
                    val parent = resolveContainer(op.parentId, index) ?: continue
                    val target = parent.childNodes.item(op.index) ?: continue
                    unregisterSubtree(target, index)
                    parent.removeChild(target)
                }

                is SemanticDomOperation.UpdateText -> {
                    val parent = resolveContainer(op.parentId, index) ?: continue
                    val target = parent.childNodes.item(op.index)
                    when {
                        target != null && target.nodeType == Node.TEXT_NODE -> {
                            target.textContent = op.value
                        }

                        target != null -> {
                            parent.replaceChild(document.createTextNode(op.value), target)
                        }

                        else -> {
                            parent.appendChild(document.createTextNode(op.value))
                        }
                    }
                }

                is SemanticDomOperation.SetAttribute -> {
                    val element = index[op.elementId] ?: continue
                    setSafeAttribute(element, op.name, op.value)
                }

                is SemanticDomOperation.RemoveAttribute -> {
                    val element = index[op.elementId] ?: continue
                    element.removeAttribute(op.name)
                    if (op.name == "value") {
                        when (element) {
                            is HTMLInputElement -> if (element.value.isNotEmpty()) element.value = ""
                            is HTMLTextAreaElement -> if (element.value.isNotEmpty()) element.value = ""
                        }
                    }
                }

                is SemanticDomOperation.ReplaceTag -> {
                    val oldElement = index[op.elementId] ?: continue
                    val parent = oldElement.parentNode ?: continue
                    val newElement = document.createElement(op.tag.htmlName)
                    val attrs = oldElement.attributes
                    for (i in 0 until attrs.length) {
                        val attr = attrs.item(i) ?: continue
                        setSafeAttribute(newElement, attr.name, attr.value)
                    }
                    while (oldElement.firstChild != null) {
                        newElement.appendChild(oldElement.firstChild!!)
                    }
                    parent.replaceChild(newElement, oldElement)
                    index[op.elementId] = newElement
                }

                is SemanticDomOperation.MoveChild -> {
                    if (op.fromIndex == op.toIndex) continue
                    val parent = resolveContainer(op.parentId, index) ?: continue
                    val moving = parent.childNodes.item(op.fromIndex) ?: continue
                    parent.removeChild(moving)
                    insertAt(parent, op.toIndex, moving)
                }
            }
        }
    }

    /**
     * Replaces all children of [root] with the freshly constructed DOM subtree for [tree],
     * repopulating [index] with every created element identifier. Intended for initial rendering
     * when no SSG markup is present or for test setup.
     */
    fun render(tree: HtmlSemanticNode, index: MutableMap<String, Element>) {
        while (root.firstChild != null) {
            root.removeChild(root.firstChild!!)
        }
        index.clear()
        appendChildren(root, tree, index)
    }

    private fun appendChildren(
        parent: Element,
        node: HtmlSemanticNode,
        index: MutableMap<String, Element>,
    ) {
        for (child in HtmlSemanticDomModel.childrenOf(node)) {
            when (child) {
                is HtmlSemanticDomChild.Text -> {
                    parent.appendChild(document.createTextNode(child.value))
                }

                is HtmlSemanticDomChild.Element -> {
                    val element = createElementShell(child.node)
                    if (child.node.id.isNotEmpty()) {
                        index[child.node.id] = element
                    }
                    appendChildren(element, child.node, index)
                    parent.appendChild(element)
                }
            }
        }
    }

    private fun createElementShell(node: HtmlSemanticNode): Element {
        val spec = requireNotNull(node.spec) { "Cannot create DOM element for untagged node" }
        val element = document.createElement(spec.tag.htmlName)
        for ((name, value) in HtmlSemanticAttributes.of(node)) {
            setSafeAttribute(element, name, value)
        }
        return element
    }

    private fun setSafeAttribute(element: Element, name: String, value: String) {
        val sanitized = HtmlAttributePolicy.sanitizeValue(name, value) ?: return
        element.setAttribute(name, sanitized)
        if (name == "value") {
            when (element) {
                is HTMLInputElement -> if (element.value != sanitized) element.value = sanitized
                is HTMLTextAreaElement -> if (element.value != sanitized) element.value = sanitized
            }
        }
    }

    private fun resolveContainer(id: String, index: Map<String, Element>): Element? =
        if (id == SemanticId.ROOT_ID) root else index[id]

    private fun insertAt(parent: Element, index: Int, node: Node) {
        val reference = if (index < parent.childNodes.length) {
            parent.childNodes.item(index)
        } else {
            null
        }
        parent.insertBefore(node, reference)
    }

    private fun unregisterSubtree(node: Node, index: MutableMap<String, Element>) {
        if (node.nodeType != Node.ELEMENT_NODE) return
        val element = node as Element
        val id = element.getAttribute("data-cmp-id")
        if (!id.isNullOrEmpty() && index[id] === element) {
            index.remove(id)
        }
        val childNodes = element.childNodes
        for (i in 0 until childNodes.length) {
            val child = childNodes.item(i) ?: continue
            unregisterSubtree(child, index)
        }
    }
}
