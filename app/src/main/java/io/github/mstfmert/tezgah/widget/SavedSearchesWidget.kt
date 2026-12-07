package io.github.mstfmert.tezgah.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import androidx.core.widget.RemoteViewsCompat
import io.github.mstfmert.tezgah.MainActivity
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.notify.DeepLinks
import io.github.mstfmert.tezgah.notify.Notifications
import io.github.mstfmert.tezgah.notify.SavedSearchAlertScheduler
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import io.github.mstfmert.tezgah.shared.listingQueryOf
import java.util.Date
import io.github.mstfmert.tezgah.core.ui.R as UiR

/** One row of the widget: a saved search and how many listings arrived since it was last opened. */
data class WidgetRow(val id: String, val title: String, val subtitle: String, val newCount: Int)

/** What the widget shows. */
sealed interface WidgetState {
    data object SignedOut : WidgetState

    data class Searches(val rows: List<WidgetRow>, val checkedAt: Long) : WidgetState
}

/**
 * Names each saved search the way the home screen does (its words, else its category, else "all
 * listings") and puts the ones with news first, most news first, keeping the server's order otherwise.
 */
fun widgetRows(searches: List<SavedSearchDto>, catalog: CatalogDto, turkish: Boolean, allListings: String): List<WidgetRow> =
    searches.sortedByDescending { it.newCount }.map { search ->
        val query = listingQueryOf(search.parameters)
        val category = query.categoryId?.let(catalog::category)?.let { if (turkish) it.nameTr else it.nameEn }
        val text = query.text.trim()
        val title = when {
            text.isNotEmpty() -> "“$text”"
            category != null -> category
            else -> allListings
        }
        val place = listOf(query.district, query.city).filter { it.isNotBlank() }.joinToString(", ")
        val subtitle = listOfNotNull(category.takeIf { text.isNotEmpty() }, place.ifEmpty { null }).joinToString(" · ")
        WidgetRow(search.id, title, subtitle, search.newCount)
    }

/**
 * The home-screen widget: saved searches with their new listings. A RemoteViews widget drawn from
 * XML layouts, refreshed by the saved-search WorkManager job (no system update period); a tap on a
 * search opens it in the app and resets its count.
 */
object SavedSearchesWidget {
    private const val REQUEST_OPEN_SEARCH = 41

    fun show(context: Context, state: WidgetState) {
        val manager = AppWidgetManager.getInstance(context)
        ids(context).forEach { id -> manager.updateAppWidget(id, views(context, id, state)) }
    }

    /** Whether the widget is on a home screen at all; nothing needs refreshing otherwise. */
    fun isPlaced(context: Context): Boolean = ids(context).isNotEmpty()

    private fun ids(context: Context): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, SavedSearchesWidgetProvider::class.java))

    private fun views(context: Context, widgetId: Int, state: WidgetState): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_saved_searches)
        val home = Notifications.open(context, DeepLinks.HOME)
        views.setOnClickPendingIntent(R.id.widget_header, home)

        val rows = (state as? WidgetState.Searches)?.rows.orEmpty()
        val message = when {
            state is WidgetState.SignedOut -> UiR.string.widget_signed_out
            rows.isEmpty() -> UiR.string.widget_empty
            else -> null
        }
        views.setViewVisibility(R.id.widget_list, if (message == null) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_empty, if (message == null) View.GONE else View.VISIBLE)
        message?.let { views.setTextViewText(R.id.widget_empty, context.getString(it)) }
        views.setOnClickPendingIntent(R.id.widget_empty, home)
        views.setTextViewText(
            R.id.widget_updated,
            (state as? WidgetState.Searches)?.let { DateFormat.getTimeFormat(context).format(Date(it.checkedAt)) }.orEmpty(),
        )

        val items = RemoteViewsCompat.RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(1)
            .apply { rows.forEach { row -> addItem(row.id.hashCode().toLong(), item(context, row)) } }
            .build()
        RemoteViewsCompat.setRemoteAdapter(context, views, widgetId, R.id.widget_list, items)
        // Each row fills in its own link; the template must be mutable for that, and it is explicit,
        // so only MainActivity can receive it.
        views.setPendingIntentTemplate(
            R.id.widget_list,
            PendingIntent.getActivity(
                context,
                REQUEST_OPEN_SEARCH,
                Intent(Intent.ACTION_VIEW, null, context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            ),
        )
        return views
    }

    private fun item(context: Context, row: WidgetRow): RemoteViews = RemoteViews(context.packageName, R.layout.widget_saved_search_item).apply {
        setTextViewText(R.id.item_title, row.title)
        val subtitle = row.subtitle.ifEmpty { if (row.newCount == 0) context.getString(UiR.string.widget_no_news) else "" }
        setTextViewText(R.id.item_subtitle, subtitle)
        setViewVisibility(R.id.item_subtitle, if (subtitle.isEmpty()) View.GONE else View.VISIBLE)
        val badge = when {
            row.newCount >= Rules.SAVED_SEARCH_NEW_CAP -> context.getString(UiR.string.saved_search_new_many, row.newCount)
            row.newCount > 0 -> context.getString(UiR.string.saved_search_new, row.newCount)
            else -> null
        }
        setViewVisibility(R.id.item_badge, if (badge == null) View.GONE else View.VISIBLE)
        badge?.let { setTextViewText(R.id.item_badge, it) }
        setOnClickFillInIntent(R.id.item_root, Intent().setData(DeepLinks.savedSearch(row.id).toUri()))
    }
}

/** Placed on the home screen (or resized): fetch fresh counts, which also redraws the widget. */
class SavedSearchesWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SavedSearchAlertScheduler.refreshNow(context)
    }
}
