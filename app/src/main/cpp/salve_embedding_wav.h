#pragma once
#include <cstddef>
#include <cstdint>
#include <string>

namespace salve_embedding_wav {
// Strict canonical mono PCM16/16kHz RIFF; all bytes belong to one bounded clip.
inline uint32_t le(const std::string & v,size_t p,size_t n) {
    uint32_t out=0; for(size_t i=0;i<n;++i)out|=uint32_t(static_cast<unsigned char>(v[p+i]))<<(i*8);
    return out;
}
inline bool valid(const std::string & v) {
    if(v.size()<44+16000||v.size()>44+192000||v.compare(0,4,"RIFF")||v.compare(8,8,"WAVEfmt ")
       ||v.compare(36,4,"data"))return false;
    const size_t pcm=v.size()-44;
    return !(pcm&1)&&le(v,4,4)==v.size()-8&&le(v,16,4)==16&&le(v,20,2)==1&&le(v,22,2)==1
        &&le(v,24,4)==16000&&le(v,28,4)==32000&&le(v,32,2)==2&&le(v,34,2)==16&&le(v,40,4)==pcm;
}
}
