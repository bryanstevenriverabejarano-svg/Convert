#pragma once
#include <stdexcept>
#include <string>

namespace salve_media_prompt {

// Same WAV detection already used to require AUDIO tokens rather than IMAGE tokens.
inline bool is_wav(const std::string & media) {
    return media.size() >= 12 && media.compare(0, 4, "RIFF") == 0
            && media.compare(8, 4, "WAVE") == 0;
}

// Gemma 4's model card recommends image before text and audio after text.
// Enable the latter only for the explicit local literal-audio diagnostic;
// keep all existing image/ordinary conversation prompts unchanged.
inline std::string insert_marker(const std::string & text, const std::string & marker,
                                 bool has_media, bool wav, bool diagnostic_audio_after_text) {
    if (diagnostic_audio_after_text) {
        if (!has_media || !wav) throw std::invalid_argument("El diagnóstico requiere entrada de audio WAV");
        return text + "\n" + marker;
    }
    return has_media ? marker + "\n" + text : text;
}

} // namespace salve_media_prompt
