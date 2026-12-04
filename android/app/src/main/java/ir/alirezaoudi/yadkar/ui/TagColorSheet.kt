package ir.alirezaoudi.yadkar.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.ChipGroup
import ir.alirezaoudi.yadkar.R
import ir.alirezaoudi.yadkar.data.TagColors

/**
 * Palette for one tag: twelve ready colours plus «بدون رنگ».
 *
 * The choice is published as a fragment result the moment a swatch is tapped, so the caller saves
 * and pushes it in one step. A result (rather than a lambda field) also survives the activity being
 * recreated while the sheet is open — the colour still lands instead of silently vanishing.
 *
 * The preview chip is built by [TagColorGrid], i.e. with the same tint and contrast maths the task
 * card uses, so what is previewed here is exactly what the card will show.
 */
class TagColorSheet : BottomSheetDialogFragment() {

    private lateinit var tag: String
    private var current: String? = null

    companion object {
        const val RESULT_KEY = "tag-color-result"
        const val ARG_TAG = "tag"
        const val ARG_COLOR = "color"

        fun newInstance(tag: String, current: String?) = TagColorSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_TAG, tag)
                putString(ARG_COLOR, current)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tag = arguments?.getString(ARG_TAG).orEmpty()
        current = arguments?.getString(ARG_COLOR)?.takeIf { TagColors.isValid(it) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.sheet_tag_color, container, false)

    override fun onViewCreated(v: View, saved: Bundle?) {
        val ctx = requireContext()
        v.findViewById<TextView>(R.id.tvColorTitle).text = ctx.getString(R.string.tag_color_title, tag)
        v.findViewById<ImageView>(R.id.ivNoColorCheck).visibility =
            if (current == null) View.VISIBLE else View.INVISIBLE

        TagColorGrid.previewChip(ctx, v.findViewById<ChipGroup>(R.id.previewGroup), tag, current)

        TagColorGrid.fill(v.findViewById<GridLayout>(R.id.swatchGrid), current) { hex ->
            publish(hex)
            dismiss()
        }

        v.findViewById<View>(R.id.btnNoColor).setOnClickListener {
            publish(null)
            dismiss()
        }
    }

    /** `color` is null for «بدون رنگ», which the caller turns into a colour tombstone. */
    private fun publish(color: String?) {
        parentFragmentManager.setFragmentResult(
            RESULT_KEY,
            Bundle().apply {
                putString(ARG_TAG, tag)
                putString(ARG_COLOR, color)
            },
        )
    }
}
