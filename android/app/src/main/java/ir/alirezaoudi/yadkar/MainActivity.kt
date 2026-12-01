package ir.alirezaoudi.yadkar

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import ir.alirezaoudi.yadkar.reminder.ReminderScheduler
import ir.alirezaoudi.yadkar.ui.CalendarFragment
import ir.alirezaoudi.yadkar.ui.EditTaskSheet
import ir.alirezaoudi.yadkar.ui.StatsFragment
import ir.alirezaoudi.yadkar.ui.TasksFragment

class MainActivity : AppCompatActivity(), EditTaskSheet.Parent {
    private lateinit var pager: ViewPager2
    private lateinit var bottomNav: BottomNavigationView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ReminderScheduler.createChannel(this)
        setContentView(R.layout.activity_main)

        pager = findViewById(R.id.pager)
        bottomNav = findViewById(R.id.bottomNav)
        val fab = findViewById<FloatingActionButton>(R.id.fab)

        pager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = 4
            override fun createFragment(pos: Int): Fragment = when (pos) {
                0 -> TasksFragment.newInstance("all")
                1 -> TasksFragment.newInstance("today")
                2 -> CalendarFragment()
                else -> StatsFragment()
            }
        }
        pager.isUserInputEnabled = false
        pager.offscreenPageLimit = 3

        bottomNav.setOnItemSelectedListener { item ->
            pager.currentItem = when (item.itemId) {
                R.id.nav_tasks -> 0
                R.id.nav_today -> 1
                R.id.nav_calendar -> 2
                else -> 3
            }
            true
        }

        fab.setOnClickListener { EditTaskSheet().show(supportFragmentManager, "edit") }
    }

    override fun onSaved() {
        (supportFragmentManager.fragments.getOrNull(pager.currentItem) as? TasksFragment)?.reload()
        (supportFragmentManager.fragments.getOrNull(2) as? CalendarFragment)?.reload()
        (supportFragmentManager.fragments.getOrNull(3) as? StatsFragment)?.reload()
    }
}
