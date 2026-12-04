# Dolby Atmos test fixture

`dolby_atmos_test.mp4` is the unmodified `sample_eac3joc.mp4` fixture from
AndroidX Media, under the accompanying Apache 2.0 license (`LICENSE-media.txt`).

Source:
https://github.com/androidx/media/blob/8c6678b657ede1e7883fc164ef73ed483c7796c3/libraries/test_data/src/test/assets/media/mp4/sample_eac3joc.mp4

Format: E-AC-3 JOC, 48 kHz, 6 channels, 640 kbit/s, 2.048 seconds.
The test disables encoded passthrough to exercise local decoding and PCM output.
