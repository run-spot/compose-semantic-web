package run.thespot.semantic.core

/**
 * Atomic DOM mutation emitted by [SemanticDomDiff] to transform a semantic DOM from a previous
 * [HtmlSemanticNode] tree into a next tree without recreating matched elements.
 */
sealed interface SemanticDomOperation {
    /**
     * Inserts a single child node ([HtmlSemanticDomChild.Text] or [HtmlSemanticDomChild.Element])
     * into the container identified by [parentId] at [index].
     *
     * When [child] is an element with descendants, [SemanticDomDiff] emits subsequent [InsertChild]
     * operations in pre-order to populate that element's children.
     */
    data class InsertChild(
        val parentId: String,
        val index: Int,
        val child: HtmlSemanticDomChild,
    ) : SemanticDomOperation

    /** Removes the child node at [index] from the container identified by [parentId]. */
    data class RemoveChild(val parentId: String, val index: Int) : SemanticDomOperation

    /** Updates the text content of the text node at [index] inside [parentId] to [value]. */
    data class UpdateText(val parentId: String, val index: Int, val value: String) : SemanticDomOperation

    /** Sets attribute [name] to [value] on the element identified by [elementId]. */
    data class SetAttribute(val elementId: String, val name: String, val value: String) : SemanticDomOperation

    /** Removes attribute [name] from the element identified by [elementId]. */
    data class RemoveAttribute(val elementId: String, val name: String) : SemanticDomOperation

    /**
     * Replaces the HTML element identified by [elementId] with a new element whose tag is [tag],
     * preserving its attributes (until subsequent attribute operations run) and moving its existing
     * child nodes into the replacement element.
     */
    data class ReplaceTag(val elementId: String, val tag: HtmlTag) : SemanticDomOperation

    /**
     * Moves the child currently at [fromIndex] inside [parentId] so that it occupies [toIndex]
     * after removal and re-insertion.
     */
    data class MoveChild(val parentId: String, val fromIndex: Int, val toIndex: Int) : SemanticDomOperation
}

/**
 * Deterministic tree differ that computes the minimal ordered list of [SemanticDomOperation]s
 * transforming a DOM representing `previous` into a DOM representing `next`.
 */
object SemanticDomDiff {
    /**
     * Computes the operations needed to transform [previous] into [next].
     *
     * [next] must already carry `data-cmp-id` values (for example from [SemanticId.assign]). When
     * [previous] is `null`, every child of every element in [next] is emitted as [SemanticDomOperation.InsertChild]
     * in pre-order so each parent element is created before its children are inserted.
     */
    fun diff(previous: HtmlSemanticNode?, next: HtmlSemanticNode): List<SemanticDomOperation> {
        val ops = mutableListOf<SemanticDomOperation>()
        if (previous == null) {
            emitInsertSubtreeChildren(next, ops)
            return ops
        }

        if (previous.spec != null && next.spec != null) {
            diffElement(previous, next, ops)
        } else {
            diffChildren(
                parentId = next.id,
                prevChildren = HtmlSemanticDomModel.childrenOf(previous),
                nextChildren = HtmlSemanticDomModel.childrenOf(next),
                ops = ops,
            )
        }
        return ops
    }

    private fun emitInsertSubtreeChildren(
        parent: HtmlSemanticNode,
        ops: MutableList<SemanticDomOperation>,
    ) {
        val children = HtmlSemanticDomModel.childrenOf(parent)
        children.forEachIndexed { index, child ->
            ops.add(SemanticDomOperation.InsertChild(parent.id, index, child))
            if (child is HtmlSemanticDomChild.Element) {
                emitInsertSubtreeChildren(child.node, ops)
            }
        }
    }

    private fun diffElement(
        previous: HtmlSemanticNode,
        next: HtmlSemanticNode,
        ops: MutableList<SemanticDomOperation>,
    ) {
        val prevSpec = previous.spec!!
        val nextSpec = next.spec!!

        if (prevSpec.tag != nextSpec.tag) {
            ops.add(SemanticDomOperation.ReplaceTag(next.id, nextSpec.tag))
        }

        val prevAttrsList = HtmlSemanticAttributes.of(previous)
        val nextAttrsList = HtmlSemanticAttributes.of(next)
        val prevAttrs = prevAttrsList.toMap()
        val nextAttrs = nextAttrsList.toMap()

        for ((name, _) in prevAttrsList) {
            if (name !in nextAttrs) {
                ops.add(SemanticDomOperation.RemoveAttribute(next.id, name))
            }
        }
        for ((name, value) in nextAttrsList) {
            if (prevAttrs[name] != value) {
                ops.add(SemanticDomOperation.SetAttribute(next.id, name, value))
            }
        }

        diffChildren(
            parentId = next.id,
            prevChildren = HtmlSemanticDomModel.childrenOf(previous),
            nextChildren = HtmlSemanticDomModel.childrenOf(next),
            ops = ops,
        )
    }

    private sealed interface WorkingChild {
        data class ElementSlot(val node: HtmlSemanticNode) : WorkingChild
        data class TextSlot(val ordinal: Int, var value: String) : WorkingChild
    }

    private fun diffChildren(
        parentId: String,
        prevChildren: List<HtmlSemanticDomChild>,
        nextChildren: List<HtmlSemanticDomChild>,
        ops: MutableList<SemanticDomOperation>,
    ) {
        val prevElementsById = LinkedHashMap<String, HtmlSemanticNode>()
        var prevTextCount = 0
        val current = ArrayList<WorkingChild>(prevChildren.size)
        for (child in prevChildren) {
            when (child) {
                is HtmlSemanticDomChild.Element -> {
                    prevElementsById[child.node.id] = child.node
                    current.add(WorkingChild.ElementSlot(child.node))
                }

                is HtmlSemanticDomChild.Text -> {
                    current.add(WorkingChild.TextSlot(prevTextCount, child.value))
                    prevTextCount++
                }
            }
        }

        val nextElementIds = HashSet<String>()
        var nextTextCount = 0
        val nextSlots = ArrayList<WorkingChild>(nextChildren.size)
        for (child in nextChildren) {
            when (child) {
                is HtmlSemanticDomChild.Element -> {
                    nextElementIds.add(child.node.id)
                    nextSlots.add(WorkingChild.ElementSlot(child.node))
                }

                is HtmlSemanticDomChild.Text -> {
                    nextSlots.add(WorkingChild.TextSlot(nextTextCount, child.value))
                    nextTextCount++
                }
            }
        }

        // Phase 1: remove children absent from `next`, from highest index to lowest so earlier
        // indices remain valid as each removal runs.
        for (index in current.lastIndex downTo 0) {
            val shouldRemove = when (val entry = current[index]) {
                is WorkingChild.ElementSlot -> entry.node.id !in nextElementIds
                is WorkingChild.TextSlot -> entry.ordinal >= nextTextCount
            }
            if (shouldRemove) {
                ops.add(SemanticDomOperation.RemoveChild(parentId, index))
                current.removeAt(index)
            }
        }

        // Phase 2: insert children present in `next` but absent from `previous`, in ascending
        // index order, populating newly inserted elements' descendants in pre-order.
        nextSlots.forEachIndexed { nextIndex, slot ->
            val child = nextChildren[nextIndex]
            val isNew = when (slot) {
                is WorkingChild.ElementSlot -> slot.node.id !in prevElementsById
                is WorkingChild.TextSlot -> slot.ordinal >= prevTextCount
            }
            if (isNew) {
                val insertIndex = minOf(nextIndex, current.size)
                ops.add(SemanticDomOperation.InsertChild(parentId, insertIndex, child))
                current.add(insertIndex, slot)
                if (child is HtmlSemanticDomChild.Element) {
                    emitInsertSubtreeChildren(child.node, ops)
                }
            }
        }

        // Phase 3: patch matched elements (in `next` document order) and update matched text nodes
        // at their current index.
        for (slot in nextSlots) {
            when (slot) {
                is WorkingChild.ElementSlot -> {
                    val prevNode = prevElementsById[slot.node.id] ?: continue
                    diffElement(prevNode, slot.node, ops)
                }

                is WorkingChild.TextSlot -> {
                    if (slot.ordinal >= prevTextCount) continue
                    val currentIndex = current.indexOfFirst {
                        it is WorkingChild.TextSlot && it.ordinal == slot.ordinal
                    }
                    if (currentIndex >= 0) {
                        val existingText = current[currentIndex] as WorkingChild.TextSlot
                        if (existingText.value != slot.value) {
                            ops.add(SemanticDomOperation.UpdateText(parentId, currentIndex, slot.value))
                            existingText.value = slot.value
                        }
                    }
                }
            }
        }

        // Phase 4: emit MoveChild last for any matched child whose position changed.
        nextSlots.forEachIndexed { toIndex, targetSlot ->
            val fromIndex = current.indexOfFirst { entry ->
                when {
                    targetSlot is WorkingChild.ElementSlot && entry is WorkingChild.ElementSlot ->
                        entry.node.id == targetSlot.node.id
                    targetSlot is WorkingChild.TextSlot && entry is WorkingChild.TextSlot ->
                        entry.ordinal == targetSlot.ordinal
                    else -> false
                }
            }
            if (fromIndex >= 0 && fromIndex != toIndex) {
                ops.add(SemanticDomOperation.MoveChild(parentId, fromIndex, toIndex))
                val moved = current.removeAt(fromIndex)
                current.add(toIndex, moved)
            }
        }
    }
}
