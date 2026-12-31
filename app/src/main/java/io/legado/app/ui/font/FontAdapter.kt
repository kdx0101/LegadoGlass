package io.legado.app.ui.font

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.view.ViewGroup
import android.view.LayoutInflater
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.ui.main.inkCard
import io.legado.app.constant.AppLog
import io.legado.app.databinding.ItemFontBinding
import io.legado.app.utils.*

class FontAdapter(private val context: Context, private val curFilePath: String, val callBack: CallBack) :
    RecyclerView.Adapter<FontAdapter.Holder>() {

    class Holder(val binding: ItemFontBinding) : RecyclerView.ViewHolder(binding.root)
    private var items: List<FileDoc> = emptyList()

    fun setItems(value: List<FileDoc>) {
        items = value.toList()
        notifyDataSetChanged()
    }

    fun getItem(position: Int) = items.getOrNull(position)
    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemFontBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.binding.run {
            root.inkCard()
            tvFont.typeface = Typeface.DEFAULT
            kotlin.runCatching {
                val typeface: Typeface? = if (item.isContentScheme) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.contentResolver
                            .openFileDescriptor(item.uri, "r")?.use {
                                Typeface.Builder(it.fileDescriptor).build()
                            }
                    } else {
                        Typeface.createFromFile(RealPathUtil.getPath(context, item.uri))
                    }
                } else {
                    Typeface.createFromFile(item.uri.path!!)
                }
                tvFont.typeface = typeface
            }.onFailure {
                it.printOnDebug()
                AppLog.put("读取字体 ${item.name} 出错\n${it.localizedMessage}", it, true)
            }
            tvFont.text = "${item.name}\n山色入墨，湖光照书。 123"
            tvFont.setLineSpacing(0f, 1.25f)
            tvFont.setTextColor(io.legado.app.ui.main.InkPalette.text)
            root.setOnClickListener {
                getItem(holder.bindingAdapterPosition)?.let(callBack::onFontSelect)
            }
            root.setOnLongClickListener {
                getItem(holder.bindingAdapterPosition)?.let(callBack::onFontRemove) ?: false
            }
            if (item.toString() == curFilePath) {
                ivChecked.visible()
            } else {
                ivChecked.invisible()
            }
        }
    }

    interface CallBack {
        fun onFontSelect(docItem: FileDoc)
        fun onFontRemove(docItem: FileDoc): Boolean = false
    }
}
