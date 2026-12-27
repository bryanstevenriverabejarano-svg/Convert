#pragma once
#include "../../app/src/main/cpp/salve_media_prompt.h"

inline bool rejects_diagnostic_without_wav(const std::string & text, const std::string & marker,
                                           bool has_media, bool wav) {
    try {
        salve_media_prompt::insert_marker(text, marker, has_media, wav, true);
        return false;
    } catch (const std::invalid_argument &) {
        return true;
    }
}

inline int run_media_prompt_order_test() {
    using salve_media_prompt::insert_marker;
    using salve_media_prompt::is_wav;
    const std::string text = "Instrucción literal";
    const std::string marker = "<media>";
    std::string wav("RIFF", 4);
    wav.append(4, '\0');
    wav.append("WAVE", 4);
    const std::string image = "\x89PNG";
    if (!is_wav(wav) || is_wav(image) || is_wav("RIFF") || is_wav("RIFF1234WEBP")) return 1;
    // The existing ordinary media/image/voice routes do not change.
    if (insert_marker(text, marker, false, false, false) != text) return 1;
    if (insert_marker(text, marker, true, false, false) != marker + "\n" + text) return 1;
    if (insert_marker(text, marker, true, true, false) != marker + "\n" + text) return 1;
    // Only the explicit WAV diagnostic uses the documented text-first order.
    if (insert_marker(text, marker, true, true, true) != text + "\n" + marker) return 1;
    if (!rejects_diagnostic_without_wav(text, marker, true, false)
            || !rejects_diagnostic_without_wav(text, marker, false, false)) return 1;
    return 0;
}
