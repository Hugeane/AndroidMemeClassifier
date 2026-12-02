package com.shanshi.androidmemeclassifier

import android.Manifest
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.shanshi.androidmemeclassifier.databinding.DialogImageMetaBinding
import com.shanshi.androidmemeclassifier.databinding.FragmentMainBinding
import com.shanshi.androidmemeclassifier.db.AppDatabase
import com.shanshi.androidmemeclassifier.db.ImageSearchRelation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainFragment : Fragment() {

    private var _binding: FragmentMainBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by viewModels()
    private lateinit var folderStore: FolderStore
    private lateinit var tabAdapter: FolderTabAdapter
    private lateinit var imageAdapter: ImageGridAdapter
    private lateinit var searchImageAdapter: ImageGridAdapter
    private lateinit var tabTouchHelper: ItemTouchHelper
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var tabDownX = 0f
    private var tabDownY = 0f
    private var tabDragStarted = false
    private val touchSlop by lazy { ViewConfiguration.get(requireContext()).scaledTouchSlop }

    private val requestImagePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            viewModel.imageCache.clear()
            refreshCurrentFolder()
        }

    private val openDocumentTree =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (_binding != null) {
                binding.buttonAddFolder.isSelected = false
            }
            if (uri != null) {
                onFolderPicked(uri)
            }
        }

    private val tabDragCallback = object : ItemTouchHelper.Callback() {

        override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
            if (viewHolder.bindingAdapterPosition == RecyclerView.NO_POSITION) {
                return 0
            }
            return makeMovementFlags(ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0)
        }

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder
        ): Boolean {
            val fromPosition = viewHolder.bindingAdapterPosition
            val toPosition = target.bindingAdapterPosition
            if (fromPosition < 0 || toPosition < 0) {
                return false
            }
            tabAdapter.moveItem(fromPosition, toPosition)
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        }

        override fun isLongPressDragEnabled(): Boolean = false

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                viewHolder?.itemView?.alpha = 0.6f
            }
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            viewHolder.itemView.alpha = 1f
            folderStore.saveFolders(viewModel.folders)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMainBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            v.setPadding(0, systemBars.top, 0, maxOf(imeBottom, systemBars.bottom))
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
        folderStore = FolderStore(requireContext().applicationContext)
        if (!viewModel.initialized) {
            viewModel.folders.addAll(folderStore.loadFolders())
            viewModel.selectedUri = viewModel.folders.firstOrNull()?.uri
            viewModel.initialized = true
        }
        setupTabs()
        setupGrid()
        setupSearch()
        updateSearchIconTint()
        viewModel.recordedPaths.observe(viewLifecycleOwner) { paths ->
            imageAdapter.recordedPaths = paths
            imageAdapter.notifyDataSetChanged()
        }
        binding.buttonPickDirectory.setOnClickListener {
            openDocumentTree.launch(null)
        }
        binding.buttonAddFolder.setOnClickListener {
            binding.buttonAddFolder.isSelected = true
            openDocumentTree.launch(null)
        }
        binding.buttonSearch.setOnClickListener {
            enterSearchMode()
        }
        if (viewModel.folders.isEmpty()) {
            showFirstLaunchPicker()
        } else {
            showTabs()
            if (viewModel.searchMode) {
                binding.searchContainer.visibility = View.VISIBLE
                binding.recyclerImages.visibility = View.GONE
                updateSearchIconTint()
                binding.editSearch.setText(viewModel.searchKeyword)
            } else {
                refreshCurrentFolder()
            }
            ensureImagePermission()
        }
    }

    private fun setupTabs() {
        tabAdapter = FolderTabAdapter(
            viewModel.folders,
            onFolderClick = { position -> selectFolder(position) },
            onFolderLongClick = { position ->
                val folder = viewModel.folders.getOrNull(position)
                if (folder != null) {
                    confirmDeleteFolder(folder)
                }
            }
        )
        tabAdapter.selectedUri = viewModel.selectedUri
        tabAdapter.dimSelection = viewModel.searchMode
        binding.tabBar.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.tabBar.adapter = tabAdapter
        tabTouchHelper = ItemTouchHelper(tabDragCallback)
        tabTouchHelper.attachToRecyclerView(binding.tabBar)
        binding.tabBar.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        tabDownX = e.x
                        tabDownY = e.y
                        tabDragStarted = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!tabDragStarted) {
                            val dx = e.x - tabDownX
                            val dy = e.y - tabDownY
                            if (dx * dx + dy * dy > touchSlop * touchSlop) {
                                val child = rv.findChildViewUnder(tabDownX, tabDownY)
                                val viewHolder = child?.let { rv.getChildViewHolder(it) }
                                if (viewHolder != null &&
                                    viewHolder.bindingAdapterPosition != RecyclerView.NO_POSITION
                                ) {
                                    tabDragStarted = true
                                    tabTouchHelper.startDrag(viewHolder)
                                }
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        tabDragStarted = false
                    }
                }
                return false
            }
        })
    }

    private fun setupGrid() {
        imageAdapter = ImageGridAdapter(
            requireContext().applicationContext.contentResolver,
            viewModel.executor,
            viewModel.mainHandler,
            onImageClick = { uri ->
                findNavController().navigate(
                    R.id.action_MainFragment_to_FullImageFragment,
                    Bundle().apply { putString(FullImageFragment.ARG_IMAGE_URI, uri.toString()) }
                )
            },
            onImageLongClick = { uri -> showImageMetaDialog(uri) }
        )
        binding.recyclerImages.layoutManager = GridLayoutManager(requireContext(), SPAN_COUNT)
        binding.recyclerImages.adapter = imageAdapter
    }

    private fun selectFolder(position: Int) {
        val folder = viewModel.folders.getOrNull(position) ?: return
        val wasSearchMode = viewModel.searchMode
        if (wasSearchMode) {
            exitSearchMode()
        }
        if (folder.uri == viewModel.selectedUri) {
            if (wasSearchMode) {
                refreshCurrentFolder()
            }
            return
        }
        viewModel.selectedUri = folder.uri
        tabAdapter.select(folder.uri)
        refreshCurrentFolder()
    }

    private fun refreshCurrentFolder() {
        if (_binding == null) {
            return
        }
        val folder = currentFolder() ?: return
        val cached = viewModel.imageCache[folder.uri]
        if (cached != null) {
            showImages(cached)
            return
        }
        binding.progressLoading.visibility = View.VISIBLE
        binding.textEmpty.visibility = View.GONE
        imageAdapter.submitList(emptyList())
        val appContext = requireContext().applicationContext
        val treeUri = Uri.parse(folder.uri)
        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            viewModel.ensureRecordedPaths(appContext)
            val imageUris = withContext(Dispatchers.IO) {
                MediaUtils.loadFolderImages(appContext, treeUri)
            }
            if (_binding == null) {
                return@launch
            }
            viewModel.imageCache[folder.uri] = imageUris
            if (viewModel.selectedUri == folder.uri) {
                showImages(imageUris)
            }
        }
    }

    private fun showImages(imageUris: List<Uri>) {
        binding.progressLoading.visibility = View.GONE
        binding.pickerContainer.visibility = View.GONE
        binding.textEmpty.visibility = if (imageUris.isEmpty()) View.VISIBLE else View.GONE
        imageAdapter.submitList(imageUris)
    }

    private fun showFirstLaunchPicker() {
        binding.tabHeader.visibility = View.GONE
        binding.tabDivider.visibility = View.GONE
        binding.progressLoading.visibility = View.GONE
        binding.textEmpty.visibility = View.GONE
        binding.pickerContainer.visibility = View.VISIBLE
    }

    private fun showTabs() {
        binding.tabHeader.visibility = View.VISIBLE
        binding.tabDivider.visibility = View.VISIBLE
        binding.pickerContainer.visibility = View.GONE
    }

    private fun onFolderPicked(uri: Uri) {
        if (_binding == null) {
            return
        }
        try {
            requireContext().contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (ignored: SecurityException) {
        }
        val documentId = MediaUtils.treeDocumentId(uri)
        val existingIndex = viewModel.folders.indexOfFirst {
            MediaUtils.treeDocumentId(Uri.parse(it.uri)) == documentId
        }
        if (existingIndex >= 0) {
            Toast.makeText(requireContext(), R.string.folder_already_added, Toast.LENGTH_SHORT).show()
            selectFolder(existingIndex)
            return
        }
        val folder = Folder(uri.toString(), MediaUtils.folderName(requireContext(), uri))
        if (viewModel.searchMode) {
            exitSearchMode()
        }
        viewModel.folders.add(folder)
        folderStore.saveFolders(viewModel.folders)
        tabAdapter.notifyItemInserted(viewModel.folders.size - 1)
        showTabs()
        viewModel.selectedUri = folder.uri
        tabAdapter.select(folder.uri)
        binding.tabBar.smoothScrollToPosition(viewModel.folders.size - 1)
        ensureImagePermission()
        refreshCurrentFolder()
    }

    private fun ensureImagePermission() {
        if (!MediaUtils.hasImagePermission(requireContext())) {
            requestImagePermission.launch(Manifest.permission.READ_MEDIA_IMAGES)
        }
    }

    private fun currentFolder(): Folder? =
        viewModel.folders.firstOrNull { it.uri == viewModel.selectedUri }

    private fun setupSearch() {
        searchImageAdapter = ImageGridAdapter(
            requireContext().applicationContext.contentResolver,
            viewModel.executor,
            viewModel.mainHandler,
            onImageClick = { uri ->
                findNavController().navigate(
                    R.id.action_MainFragment_to_FullImageFragment,
                    Bundle().apply { putString(FullImageFragment.ARG_IMAGE_URI, uri.toString()) }
                )
            },
            onImageLongClick = { uri -> MediaUtils.shareImage(requireContext(), uri) }
        )
        binding.recyclerSearchResults.layoutManager = GridLayoutManager(requireContext(), SPAN_COUNT)
        binding.recyclerSearchResults.adapter = searchImageAdapter
        binding.editSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            }

            override fun afterTextChanged(s: Editable?) {
                performSearch(s?.toString()?.trim().orEmpty())
            }
        })
        binding.editSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch(binding.editSearch.text.toString().trim())
                true
            } else {
                false
            }
        }
    }

    private fun performSearch(keyword: String) {
        viewModel.searchKeyword = keyword
        searchJob?.cancel()
        if (keyword.isEmpty()) {
            searchImageAdapter.submitList(emptyList())
            binding.textSearchEmpty.visibility = View.GONE
            return
        }
        searchJob = viewLifecycleOwner.lifecycleScope.launch {
            val results = AppDatabase.get(requireContext()).imageSearchRelationDao().search(keyword)
            if (_binding == null) {
                return@launch
            }
            val imageUris = results.map { Uri.parse(it.filePath) }
            searchImageAdapter.submitList(imageUris)
            binding.textSearchEmpty.visibility = if (imageUris.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun enterSearchMode() {
        viewModel.searchMode = true
        tabAdapter.dimSelection = true
        tabAdapter.notifyDataSetChanged()
        binding.searchContainer.visibility = View.VISIBLE
        binding.recyclerImages.visibility = View.GONE
        binding.progressLoading.visibility = View.GONE
        binding.textEmpty.visibility = View.GONE
        binding.pickerContainer.visibility = View.GONE
        updateSearchIconTint()
        binding.editSearch.setText(viewModel.searchKeyword)
        binding.editSearch.requestFocus()
        binding.editSearch.post {
            if (_binding != null) {
                val imm = requireContext().getSystemService(InputMethodManager::class.java)
                imm.showSoftInput(binding.editSearch, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun exitSearchMode() {
        viewModel.searchMode = false
        tabAdapter.dimSelection = false
        tabAdapter.notifyDataSetChanged()
        binding.searchContainer.visibility = View.GONE
        binding.recyclerImages.visibility = View.VISIBLE
        updateSearchIconTint()
        val imm = requireContext().getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(binding.editSearch.windowToken, 0)
    }

    private fun updateSearchIconTint() {
        val active = viewModel.searchMode
        binding.buttonSearch.isSelected = active
        val colorRes =
            if (active) {
                R.color.meme_icon_on_active
            } else {
                R.color.meme_icon_on_inactive
            }
        binding.buttonSearch.imageTintList =
            ColorStateList.valueOf(ContextCompat.getColor(requireContext(), colorRes))
    }

    private fun confirmDeleteFolder(folder: Folder) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_folder_title)
            .setMessage(getString(R.string.delete_folder_message))
            .setPositiveButton(R.string.delete) { _, _ -> deleteFolder(folder) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun deleteFolder(folder: Folder) {
        val index = viewModel.folders.indexOf(folder)
        if (index < 0) {
            return
        }
        viewModel.folders.removeAt(index)
        folderStore.saveFolders(viewModel.folders)
        tabAdapter.notifyItemRemoved(index)
        viewModel.imageCache.remove(folder.uri)
        if (viewModel.selectedUri == folder.uri) {
            val next = viewModel.folders.firstOrNull()
            viewModel.selectedUri = next?.uri
            tabAdapter.select(next?.uri)
            if (next == null) {
                showFirstLaunchPicker()
            } else {
                refreshCurrentFolder()
            }
        }
        viewModel.markFolderImagesDeleted(requireContext().applicationContext, folder.uri)
        Toast.makeText(requireContext(), R.string.folder_deleted, Toast.LENGTH_SHORT).show()
    }

    private fun showImageMetaDialog(uri: Uri) {
        val context = requireContext()
        val dialogBinding = DialogImageMetaBinding.inflate(layoutInflater)
        val filePath = uri.toString()
        dialogBinding.textFilePath.text = filePath

        val typeOptions = listOf(MEME_TYPE_STATIC, MEME_TYPE_GIF)
        dialogBinding.spinnerMemeType.adapter =
            ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, typeOptions)
        val defaultType =
            if (context.contentResolver.getType(uri) == "image/gif") MEME_TYPE_GIF else MEME_TYPE_STATIC
        dialogBinding.spinnerMemeType.setSelection(typeOptions.indexOf(defaultType))

        val dao = AppDatabase.get(context).imageSearchRelationDao()
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.image_meta_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            val existing = dao.findByFilePath(filePath)
            if (_binding == null) {
                return@launch
            }
            if (existing != null) {
                val typeIndex = typeOptions.indexOf(existing.memeType)
                dialogBinding.spinnerMemeType.setSelection(if (typeIndex >= 0) typeIndex else 0)
                dialogBinding.editMemeStyle.setText(existing.memeStyle)
                dialogBinding.editOcrText.setText(existing.ocrText)
                dialogBinding.editKeyword.setText(existing.keyword)
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                isEnabled = true
                setOnClickListener {
                    val item = ImageSearchRelation(
                        filePath = filePath,
                        memeType = typeOptions[dialogBinding.spinnerMemeType.selectedItemPosition],
                        memeStyle = dialogBinding.editMemeStyle.text.toString().trim(),
                        ocrText = dialogBinding.editOcrText.text.toString().trim(),
                        keyword = dialogBinding.editKeyword.text.toString().trim()
                    )
                    viewLifecycleOwner.lifecycleScope.launch {
                        dao.upsertByFilePath(item)
                        viewModel.markRecorded(filePath)
                        if (_binding != null) {
                            Toast.makeText(requireContext(), R.string.meta_saved, Toast.LENGTH_SHORT).show()
                        }
                    }
                    dialog.dismiss()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val SPAN_COUNT = 5
        private const val MEME_TYPE_STATIC = "STATIC"
        private const val MEME_TYPE_GIF = "GIF"
    }
}
