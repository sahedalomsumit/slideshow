package com.sahed.slideshow

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.sahed.slideshow.databinding.ItemPhotoBinding
import java.io.File

class PhotoAdapter(private val onRemove: (Int) -> Unit) :
    RecyclerView.Adapter<PhotoAdapter.PhotoHolder>() {

    private val items = mutableListOf<File>()

    @SuppressLint("NotifyDataSetChanged") // The list changes wholesale on add, remove, or undo.
    fun submit(files: List<File>) {
        items.clear()
        items.addAll(files)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PhotoHolder {
        val binding = ItemPhotoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PhotoHolder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: PhotoHolder, position: Int) {
        holder.bind(items[position], position, items.size)
    }

    override fun onViewRecycled(holder: PhotoHolder) {
        ImageLoader.clear(holder.binding.photoImage)
        super.onViewRecycled(holder)
    }

    inner class PhotoHolder(val binding: ItemPhotoBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(file: File, position: Int, total: Int) {
            val context = binding.root.context
            binding.photoImage.contentDescription =
                context.getString(R.string.photo_desc, position + 1, total)
            binding.removeButton.contentDescription =
                context.getString(R.string.remove_photo, position + 1)
            binding.removeButton.setOnClickListener {
                val current = bindingAdapterPosition
                if (current != RecyclerView.NO_POSITION) onRemove(current)
            }
            ImageLoader.load(file, binding.photoImage, 300)
        }
    }
}
