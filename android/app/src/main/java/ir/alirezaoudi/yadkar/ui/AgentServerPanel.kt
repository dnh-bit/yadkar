package ir.alirezaoudi.yadkar.ui

import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.textfield.TextInputLayout
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.AgentServer

/** The active address is never read from the draft. Collapsing a section keeps its edits. */
internal class AgentServerPanel(private val root: View, initial: AgentServer) {
    private val input = root.findViewById<EditText>(R.id.etAgentServerUrl)
    private val field = root.findViewById<TextInputLayout>(R.id.layoutAgentUrl)
    private val reset = root.findViewById<View>(R.id.agentReset)
    private val editor = root.findViewById<View>(R.id.agentEditor)
    private val advanced = root.findViewById<TextView>(R.id.agentAdvanced)
    private var active = initial
    private var resetRequested = false

    init {
        fun disclosure(button: TextView, group: View, title: Int) {
            fun update() {
                button.text = (if (group.isVisible) "−  " else "+  ") + root.context.getString(title)
            }
            update()
            button.setOnClickListener { group.isVisible = !group.isVisible; update() }
        }
        disclosure(advanced, editor, R.string.agent_advanced)
        disclosure(root.findViewById(R.id.agentGuideButton), root.findViewById(R.id.agentGuide), R.string.agent_tutorial)
        input.doAfterTextChanged {
            field.error = null
            field.helperText = null
            resetRequested = false
            reset.isVisible = !active.isDefault || !it.isNullOrBlank()
        }
        reset.setOnClickListener {
            input.setText("")
            resetRequested = true
            if (!active.isDefault) field.helperText = root.context.getString(R.string.agent_pending_default)
        }
        bind(initial)
    }

    fun bind(server: AgentServer) {
        active = server
        root.findViewById<TextView>(R.id.tvAgentServerLabel).setText(
            if (server.isDefault) R.string.agent_default_server else R.string.agent_custom_server)
        root.findViewById<TextView>(R.id.agentCurrentAddress).apply {
            text = server.editorText
            isVisible = !server.isDefault
        }
        input.setText(server.editorText)
    }

    fun selection(): AgentServer? {
        val draft = input.text.toString()
        if (resetRequested || (active.isDefault && draft.isBlank())) return active.reset()
        val result = AgentServer.custom(draft)
        if (result == null) {
            if (!editor.isVisible) advanced.performClick()
            field.error = root.context.getString(R.string.agent_invalid_url)
            input.requestFocus()
        }
        return result
    }
}
