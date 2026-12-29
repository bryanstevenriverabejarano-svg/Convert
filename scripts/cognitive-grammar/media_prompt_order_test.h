#pragma once
#include "../../app/src/main/cpp/salve_media_prompt.h"
#include "../../app/src/main/cpp/salve_embedding_wav.h"

inline bool rejects_diagnostic_without_wav(const std::string & text, const std::string & marker,
                                           bool has_media, bool wav) {
    try {
        salve_media_prompt::insert_marker(text, marker, has_media, wav, true);
        return false;
    } catch (const std::invalid_argument &) {
        return true;
    }
}

inline std::string canonical_pcm(size_t count) {
    std::string v(44+count,'\0');
    const auto set=[&](size_t pos,uint32_t value,size_t bytes){for(size_t i=0;i<bytes;++i)v[pos+i]=char((value>>(8*i))&255);};
    v.replace(0,4,"RIFF");v.replace(8,8,"WAVEfmt ");v.replace(36,4,"data");
    set(4,uint32_t(v.size()-8),4);set(16,16,4);set(20,1,2);set(22,1,2);
    set(24,16000,4);set(28,32000,4);set(32,2,2);set(34,16,2);set(40,uint32_t(count),4);
    return v;
}
inline bool test_embedding_pcm() {
    using salve_embedding_wav::valid;
    if(!valid(canonical_pcm(64000))||!valid(canonical_pcm(75008))||!valid(canonical_pcm(16000))
            ||!valid(canonical_pcm(192000)))return false;
    if(valid(canonical_pcm(15998))||valid(canonical_pcm(192002))||valid(canonical_pcm(75009))||valid("RIFF1234WAVE"))return false;
    const size_t offsets[]={0,4,8,12,16,20,22,24,28,32,34,36,40};
    for(size_t p:offsets){auto v=canonical_pcm(75008);v[p]=char(v[p]^1);if(valid(v))return false;}
    auto truncated=canonical_pcm(75008);truncated.pop_back();return !valid(truncated);
}
inline int run_media_prompt_order_test() {
    if (!test_embedding_pcm()) return 1;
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
