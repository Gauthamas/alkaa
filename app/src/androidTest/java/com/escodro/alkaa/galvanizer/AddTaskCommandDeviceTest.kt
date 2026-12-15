package com.escodro.alkaa.galvanizer

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.escodro.alkaa.MainActivity
import com.escodro.domain.model.Task
import com.escodro.domain.repository.TaskWithCategoryRepository
import com.escodro.domain.usecase.task.DeleteTask
import `in`.gauthama.galvanizer.android.GalvanizerBar
import `in`.gauthama.galvanizer.core.ActionSpec
import `in`.gauthama.galvanizer.core.ExecResult
import `in`.gauthama.galvanizer.core.MapResult
import `in`.gauthama.galvanizer.core.Mapper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.mp.KoinPlatform
import java.time.LocalDate

/**
 * Adds the same task once with the task sheet and once with the command bar, then compares the
 * two stored rows field by field. Without the model file on the device the bar is attached here
 * with a scripted mapper, so the test does not depend on the model's answer.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
internal class AddTaskCommandDeviceTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val koin get() = KoinPlatform.getKoin()

    private val title = "buy milk ${System.currentTimeMillis() % 100_000}"

    @After
    fun tearDown() = runBlocking {
        val delete: DeleteTask = koin.get()
        rows().forEach { delete(it) }
    }

    @Test
    fun add_task_through_the_screen_and_through_the_bar_stores_the_same_row() {
        // 1. Through the screen: the Add task button, the title, then Add.
        compose.waitUntilAtLeastOneExists(hasContentDescription("Add task"), TIMEOUT_MS)
        compose.onNodeWithContentDescription("Add task").performClick()
        compose.waitUntilAtLeastOneExists(hasSetTextAction(), TIMEOUT_MS)
        compose.onNode(hasSetTextAction()).performTextInput(title)
        compose.onNodeWithText("Add").performClick()
        waitForRows(1)

        // 2. Through the bar: one sentence, then Confirm on its preview card.
        var handle: GalvanizerBar.Handle? = null
        compose.runOnUiThread {
            val activity = compose.activity
            handle = activity.commandBar?.handle ?: GalvanizerBar.attach(
                activity,
                alkaaCommands(koin.get(), koin.get(), koin.get()),
                Scripted("add a task $title", MapResult.Call("add_task", mapOf("title" to title))),
            )
            handle!!.controller.submit("add a task $title")
        }
        compose.waitUntil(TIMEOUT_MS) { confirmButton() != null }
        compose.runOnUiThread { confirmButton()!!.performClick() }
        compose.waitUntil(TIMEOUT_MS) { handle!!.controller.lastResult is ExecResult.Done }

        // 3. Compare the two rows, every field but the generated id.
        val (screen, bar) = waitForRows(2).sortedBy { it.id }
        assertTrue(screen.id != bar.id)
        assertEquals(screen.title, bar.title)
        assertEquals(screen.description, bar.description)
        assertEquals(screen.categoryId, bar.categoryId)
        assertEquals(screen.dueDate, bar.dueDate)
        assertEquals(screen.isCompleted, bar.isCompleted)
        assertEquals(screen.creationDate, bar.creationDate)
        assertEquals(screen.completedDate, bar.completedDate)
        assertEquals(screen.isRepeating, bar.isRepeating)
        assertEquals(screen.alarmInterval, bar.alarmInterval)
        assertEquals(screen.copy(id = 0), bar.copy(id = 0))
    }

    /** The Confirm button of the bar's preview card (a View, outside the Compose tree). */
    private fun confirmButton(): View? {
        var found: View? = null
        compose.runOnUiThread { found = find(compose.activity.window.decorView) }
        return found
    }

    private fun find(view: View): View? = when {
        view is TextView && view.text.toString() == "Confirm" && view.isShown -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun rows(): List<Task> = runBlocking {
        val repository: TaskWithCategoryRepository = koin.get()
        repository.findAllTasksWithCategory().first().map { it.task }.filter { it.title == title }
    }

    private fun waitForRows(count: Int): List<Task> {
        compose.waitUntil(TIMEOUT_MS) { rows().size == count }
        return rows()
    }

    private class Scripted(private val sentence: String, private val call: MapResult) : Mapper {
        override fun map(sentence: String, actions: List<ActionSpec>, today: LocalDate) =
            if (sentence == this.sentence) call else MapResult.None
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
