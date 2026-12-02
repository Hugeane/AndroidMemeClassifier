package com.shanshi.androidmemeclassifier

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.fragment.app.Fragment
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.shanshi.androidmemeclassifier.databinding.FragmentFullImageBinding
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class FullImageFragment : Fragment() {

    private var _binding: FragmentFullImageBinding? = null
    private val binding get() = _binding!!

    private lateinit var executor: ExecutorService
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var insetsController: WindowInsetsControllerCompat
    private var previousLightStatusBars = true
    private var previousLightNavigationBars = true
    private var animatedDrawable: AnimatedImageDrawable? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFullImageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        insetsController = WindowInsetsControllerCompat(requireActivity().window, requireView())
        previousLightStatusBars = insetsController.isAppearanceLightStatusBars
        previousLightNavigationBars = insetsController.isAppearanceLightNavigationBars
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false
        val imageUri = Uri.parse(requireArguments().getString(ARG_IMAGE_URI))
        binding.buttonShare.setOnClickListener {
            MediaUtils.shareImage(requireContext(), imageUri)
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.buttonShare) { v, insets ->
            val statusBarTop = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top
            val params = v.layoutParams as FrameLayout.LayoutParams
            params.topMargin = statusBarTop + (12 * resources.displayMetrics.density).toInt()
            v.layoutParams = params
            insets
        }
        val resolver = requireContext().contentResolver
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        executor = Executors.newSingleThreadExecutor()
        executor.execute {
            val drawable = try {
                val source = ImageDecoder.createSource(resolver, imageUri)
                ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    var sampleSize = 1
                    while (info.size.width / (sampleSize * 2) >= screenWidth &&
                        info.size.height / (sampleSize * 2) >= screenHeight
                    ) {
                        sampleSize *= 2
                    }
                    decoder.setTargetSampleSize(sampleSize)
                }
            } catch (e: Exception) {
                null
            }
            mainHandler.post {
                val currentBinding = _binding ?: return@post
                currentBinding.progressLoading.visibility = View.GONE
                if (drawable != null) {
                    currentBinding.imageFull.setImageDrawable(drawable)
                    if (drawable is AnimatedImageDrawable) {
                        animatedDrawable = drawable
                        drawable.start()
                    }
                } else {
                    currentBinding.textError.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        animatedDrawable?.stop()
        animatedDrawable = null
        insetsController.isAppearanceLightStatusBars = previousLightStatusBars
        insetsController.isAppearanceLightNavigationBars = previousLightNavigationBars
        executor.shutdownNow()
        _binding = null
    }

    companion object {
        const val ARG_IMAGE_URI = "imageUri"
    }
}
