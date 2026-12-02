package com.shanshi.androidmemeclassifier

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.shanshi.androidmemeclassifier.databinding.ItemFolderTabBinding

class FolderTabAdapter(
    private val folders: MutableList<Folder>,
    private val onFolderClick: (Int) -> Unit,
    private val onFolderLongClick: (Int) -> Unit
) : RecyclerView.Adapter<FolderTabAdapter.TabViewHolder>() {

    var selectedUri: String? = null

    var dimSelection = false

    class TabViewHolder(val binding: ItemFolderTabBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TabViewHolder {
        return TabViewHolder(ItemFolderTabBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int = folders.size

    override fun onBindViewHolder(holder: TabViewHolder, position: Int) {
        val folder = folders[position]
        val textView = holder.binding.textTab
        textView.text = folder.name
        textView.isSelected = !dimSelection && folder.uri == selectedUri
        holder.itemView.setOnClickListener {
            val currentPosition = holder.bindingAdapterPosition
            if (currentPosition != RecyclerView.NO_POSITION) {
                onFolderClick(currentPosition)
            }
        }
        holder.itemView.setOnLongClickListener {
            val currentPosition = holder.bindingAdapterPosition
            if (currentPosition != RecyclerView.NO_POSITION) {
                onFolderLongClick(currentPosition)
            }
            true
        }
    }

    fun moveItem(fromPosition: Int, toPosition: Int) {
        val folder = folders.removeAt(fromPosition)
        folders.add(toPosition, folder)
        notifyItemMoved(fromPosition, toPosition)
    }

    fun select(uri: String?) {
        val previousUri = selectedUri
        selectedUri = uri
        val previousIndex = folders.indexOfFirst { it.uri == previousUri }
        val currentIndex = folders.indexOfFirst { it.uri == uri }
        if (previousIndex >= 0) {
            notifyItemChanged(previousIndex)
        }
        if (currentIndex >= 0) {
            notifyItemChanged(currentIndex)
        }
    }
}
