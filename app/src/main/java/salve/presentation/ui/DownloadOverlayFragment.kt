package salve.presentation.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import salve.presentation.viewmodel.DownloadUiState
import salve.presentation.viewmodel.ModelDownloadViewModel
import com.salve.app.databinding.FragmentDownloadOverlayBinding

class DownloadOverlayFragment : Fragment() {
    private var _binding: FragmentDownloadOverlayBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ModelDownloadViewModel by activityViewModels()
    private var hiddenState: Class<*>? = null
    private val visibilityPolicy = DownloadBannerVisibility()
    private val hideBanner = Runnable { _binding?.overlayRoot?.visibility = View.GONE }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDownloadOverlayBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.overlayCloseButton.setOnClickListener {
            hiddenState = viewModel.uiState.value?.javaClass
            binding.overlayRoot.visibility = View.GONE
        }
        viewModel.uiState.observe(viewLifecycleOwner) { state ->
            binding.overlayRoot.removeCallbacks(hideBanner)
            val presentation = when (state) {
                is DownloadUiState.Running -> DownloadBannerVisibility.State.RUNNING
                is DownloadUiState.Success -> DownloadBannerVisibility.State.SUCCESS
                is DownloadUiState.Error -> DownloadBannerVisibility.State.ERROR
                is DownloadUiState.Idle -> DownloadBannerVisibility.State.IDLE
            }
            if (!visibilityPolicy.shouldShow(presentation) || state.javaClass == hiddenState) {
                binding.overlayRoot.visibility = View.GONE
                return@observe
            }
            binding.overlayRoot.visibility = View.VISIBLE
            binding.overlayCloseButton.visibility = View.VISIBLE
            binding.overlayActionButton.visibility = View.GONE
            val model = when (state) {
                is DownloadUiState.Running -> state.model
                is DownloadUiState.Success -> state.model
                is DownloadUiState.Error -> state.model
                else -> null
            }
            binding.overlayStatus.text = (model ?: "Gemma 4 E2B") + " · descarga externa"
            when (state) {
                is DownloadUiState.Idle -> Unit
                is DownloadUiState.Running -> {
                    binding.overlayTitle.text = "Preparando el modelo local"
                    binding.overlayProgress.progress = state.percent
                    binding.overlayProgress.isIndeterminate = state.percent == 0 || state.percent == 99
                    binding.overlayMessage.text = state.message ?: ""
                    binding.overlayActionButton.visibility = View.VISIBLE
                    binding.overlayActionButton.text = "Pausar"
                    binding.overlayActionButton.setOnClickListener { viewModel.pauseDownload() }
                }
                is DownloadUiState.Success -> {
                    binding.overlayTitle.text = if (state.model == null) "Modelo local preparado" else "Componente preparado"
                    binding.overlayProgress.isIndeterminate = false
                    binding.overlayProgress.progress = 100
                    binding.overlayMessage.text = state.message ?: "Inferencia comprobada"
                    binding.overlayRoot.postDelayed(hideBanner, 5000L)
                }
                is DownloadUiState.Error -> {
                    binding.overlayTitle.text = "Modelo pendiente de preparar"
                    binding.overlayProgress.isIndeterminate = false
                    binding.overlayProgress.progress = 0
                    binding.overlayMessage.text = state.message
                    binding.overlayActionButton.visibility = View.VISIBLE
                    // Si falló por RAM no hay nada que reanudar: el modelo ya está descargado, solo hay que volver a cargarlo.
                    binding.overlayActionButton.text = if (state.message.contains("RAM")) "Intentar de nuevo" else "Reanudar por Wi-Fi"
                    binding.overlayActionButton.setOnClickListener { hiddenState = null; viewModel.retry(state.model) }
                }
            }
        }
    }

    override fun onDestroyView() {
        binding.overlayRoot.removeCallbacks(hideBanner)
        super.onDestroyView()
        _binding = null
    }
}
