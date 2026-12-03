package run.thespot.semantic.core

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SemanticPushAndKeyTest {
    @Test
    fun keyedNodesReceiveStableIdsAcrossSiblingReorders() {
        fun buildList(order: List<Pair<String, String>>): HtmlSemanticNode {
            val root = HtmlSemanticNode(null)
            val ul = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Ul, key = "items"))
            for ((k, label) in order) {
                ul.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Li, text = label, key = k)))
            }
            root.children.add(ul)
            SemanticId.assign(root)
            return root
        }

        val before = buildList(listOf("alpha" to "Alpha", "beta" to "Beta"))
        val after = buildList(listOf("gamma" to "Gamma", "beta" to "Beta", "alpha" to "Alpha"))

        assertEquals("c-k_items", before.children[0].id)
        assertEquals("c-k_items-k_alpha", before.children[0].children[0].id)
        assertEquals("c-k_items-k_beta", before.children[0].children[1].id)

        assertEquals("c-k_items-k_gamma", after.children[0].children[0].id)
        assertEquals("c-k_items-k_beta", after.children[0].children[1].id)
        assertEquals("c-k_items-k_alpha", after.children[0].children[2].id)

        val ops = SemanticDomDiff.diff(before, after)
        assertTrue(ops.any { it is SemanticDomOperation.InsertChild })
        assertTrue(ops.any { it is SemanticDomOperation.MoveChild })
        assertTrue(ops.none { it is SemanticDomOperation.RemoveChild })
    }

    @Test
    fun duplicateKeysAreDisambiguatedDeterministically() {
        val root = HtmlSemanticNode(null)
        root.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.P, text = "First", key = "dup key!")))
        root.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.P, text = "Second", key = "dup key!")))
        SemanticId.assign(root)

        assertEquals("c-k_dup_key", root.children[0].id)
        assertEquals("c-k_dup_key_1", root.children[1].id)
    }

    @Test
    fun pushRegistryTracksHierarchyBoundsClickAndInputBindings() {
        val registry = SemanticRegistry()
        var changeEvents = 0
        var boundsEvents = 0
        registry.addChangeListener { changeEvents++ }
        registry.addBoundsChangeListener { _, _ -> boundsEvents++ }

        val main = SemanticNodeEntry(HtmlSemanticSpec(HtmlTag.Main, key = "main"))
        var clicked = false
        val button = SemanticNodeEntry(
            spec = HtmlSemanticSpec(HtmlTag.Button, text = "Submit", key = "submit"),
            onClick = { clicked = true },
        )
        var typed = "hello"
        val input = SemanticNodeEntry(
            spec = HtmlSemanticSpec(HtmlTag.Input, key = "search"),
            inputBinding = SemanticInputBinding(
                value = typed,
                onValueChange = { typed = it },
                placeholder = "Search...",
                inputType = "search",
            ),
        )

        registry.register(main, parent = null)
        registry.register(button, parent = main)
        registry.register(input, parent = main)
        assertTrue(registry.isDirty)
        assertEquals(3, changeEvents)

        val snapshot = registry.snapshot()
        assertFalse(registry.isDirty)

        val buttonId = "c-k_main-k_submit"
        val inputId = "c-k_main-k_search"
        assertNotNull(snapshot.clickHandlersById[buttonId])
        snapshot.clickHandlersById[buttonId]?.invoke()
        assertTrue(clicked)

        val binding = assertNotNull(snapshot.inputBindingsById[inputId])
        assertEquals("hello", binding.value)
        binding.onValueChange("world")
        assertEquals("world", typed)

        // Bounds updates hit fast-path listener without dirtying structural version.
        val versionBeforeBounds = registry.version
        registry.updateBounds(button, SemanticBounds(10f, 20f, 120f, 40f))
        assertEquals(versionBeforeBounds, registry.version)
        assertEquals(1, boundsEvents)
        assertFalse(registry.isDirty)

        // Epsilon-close bounds updates are ignored.
        registry.updateBounds(button, SemanticBounds(10.2f, 20.1f, 120f, 40f))
        assertEquals(1, boundsEvents)
    }

    @Test
    fun asyncCoordinatorAwaitsPendingTasks() = runTest {
        val coordinator = SemanticAsyncCoordinator()
        assertFalse(coordinator.hasPending)
        assertTrue(coordinator.awaitIdle())

        val done1 = coordinator.registerPending()
        val done2 = coordinator.registerPending()
        assertTrue(coordinator.hasPending)

        val waiter = async { coordinator.awaitIdle(timeoutMillis = 2_000L) }
        delay(20)
        done1()
        assertTrue(coordinator.hasPending)
        done2()
        assertFalse(coordinator.hasPending)
        assertTrue(waiter.await())
    }
}
