package run.thespot.semantic.core

/**
 * One child in the rendered DOM of a semantic element.
 *
 * Shared by build-time HTML serialization and runtime DOM patching so both produce the exact same
 * child list for any [HtmlSemanticNode].
 */
sealed interface HtmlSemanticDomChild {
    /** A plain text node child with unescaped text [value]. */
    data class Text(val value: String) : HtmlSemanticDomChild

    /** A tagged child element represented by [node]. */
    data class Element(val node: HtmlSemanticNode) : HtmlSemanticDomChild
}

/**
 * Canonical attribute projector shared by the SSG serializer and runtime DOM patcher.
 */
object HtmlSemanticAttributes {
    /**
     * Returns the attributes [node]'s element carries, in deterministic render order:
     * `data-cmp-id` first, then `role`, `aria-label`, `href`, `src`, `alt`, `type`, `placeholder`,
     * `value`, then the remaining custom attributes sorted by name.
     *
     * Unsafe attribute names and unsafe URL values are dropped via [HtmlAttributePolicy]. `null`
     * and empty values are omitted, except `alt=""` on [HtmlTag.Img] which marks decorative images.
     */
    fun of(node: HtmlSemanticNode): List<Pair<String, String>> {
        val spec = node.spec ?: return emptyList()
        return buildList {
            if (node.id.isNotEmpty()) {
                add("data-cmp-id" to node.id)
            }

            val role = spec.role ?: spec.attributes["role"]
            if (!role.isNullOrEmpty()) {
                add("role" to role)
            }

            val ariaLabel = spec.ariaLabel ?: spec.attributes["aria-label"]
            if (!ariaLabel.isNullOrEmpty()) {
                add("aria-label" to ariaLabel)
            }

            val rawHref = spec.href ?: spec.attributes["href"]
            val href = if (rawHref != null) HtmlAttributePolicy.sanitizeValue("href", rawHref) else null
            if (href != null) {
                add("href" to href)
            }

            val rawSrc = spec.src ?: spec.attributes["src"]
            val src = if (rawSrc != null) HtmlAttributePolicy.sanitizeValue("src", rawSrc) else null
            if (src != null) {
                add("src" to src)
            }

            val alt = spec.alt ?: spec.attributes["alt"]
            if (alt != null && (spec.tag == HtmlTag.Img || alt.isNotEmpty())) {
                add("alt" to alt)
            }

            val type = spec.attributes["type"]
            if (!type.isNullOrEmpty()) {
                add("type" to type)
            }

            val placeholder = spec.attributes["placeholder"]
            if (!placeholder.isNullOrEmpty()) {
                add("placeholder" to placeholder)
            }

            val value = spec.attributes["value"]
            if (!value.isNullOrEmpty()) {
                add("value" to value)
            }

            val remainingKeys = spec.attributes.keys
                .filter { it !in HtmlAttributePolicy.reservedAttributeNames && HtmlAttributePolicy.isSafeName(it) }
                .sorted()

            for (key in remainingKeys) {
                val rawValue = spec.attributes[key]
                if (rawValue.isNullOrEmpty()) continue
                val sanitized = HtmlAttributePolicy.sanitizeValue(key, rawValue) ?: continue
                add(key to sanitized)
            }
        }
    }
}

/**
 * Canonical child-list projector shared by the SSG serializer and runtime DOM patcher.
 */
object HtmlSemanticDomModel {
    /**
     * Returns the children of [node]'s element, exactly as the HTML document represents them:
     * - a void element (`<img>`, `<input>`) has no children;
     * - an element with no tagged descendants renders its text inline: one
     *   [HtmlSemanticDomChild.Text] holding [node]'s own text joined with its direct bare-text
     *   children by a single space (empty yields no children);
     * - an element with tagged descendants renders its own text first (when present), then one
     *   child per [HtmlSemanticNode] child (bare text to [HtmlSemanticDomChild.Text], tagged to
     *   [HtmlSemanticDomChild.Element], with transparent wrappers spliced in place);
     * - a transparent container (such as the synthetic root) exposes its children directly.
     */
    fun childrenOf(node: HtmlSemanticNode): List<HtmlSemanticDomChild> {
        val spec = node.spec
        if (spec == null) {
            if (node.text != null) return emptyList()
            return buildList {
                collectTransparentChildren(node.children, this)
            }
        }

        if (spec.tag.isVoid) return emptyList()

        val hasTaggedDescendants = node.children.any { it.hasTaggedNode() }
        if (!hasTaggedDescendants) {
            val inlineText = buildList {
                val ownText = spec.text
                if (!ownText.isNullOrEmpty()) {
                    add(ownText)
                }
                for (child in node.children) {
                    if (child.spec == null && !child.text.isNullOrEmpty()) {
                        add(child.text)
                    }
                }
            }.joinToString(separator = " ")

            return if (inlineText.isNotEmpty()) {
                listOf(HtmlSemanticDomChild.Text(inlineText))
            } else {
                emptyList()
            }
        }

        return buildList {
            val ownText = spec.text
            if (!ownText.isNullOrEmpty()) {
                add(HtmlSemanticDomChild.Text(ownText))
            }
            collectTransparentChildren(node.children, this)
        }
    }

    private fun collectTransparentChildren(
        nodes: List<HtmlSemanticNode>,
        out: MutableList<HtmlSemanticDomChild>,
    ) {
        for (child in nodes) {
            when {
                child.spec != null -> out.add(HtmlSemanticDomChild.Element(child))
                !child.text.isNullOrEmpty() -> out.add(HtmlSemanticDomChild.Text(child.text))
                child.text == null -> collectTransparentChildren(child.children, out)
            }
        }
    }

    private fun HtmlSemanticNode.hasTaggedNode(): Boolean {
        if (spec != null) return true
        return children.any { it.hasTaggedNode() }
    }
}
