package com.amp39.player.audio;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import com.amp39.player.utils.EqualizerManager;
import java.nio.ByteBuffer;

/**
 * Ecualiza el audio dentro del reproductor, antes de enviarlo al sistema: el ajuste está presente
 * desde la primera muestra y no depende de cuándo active el teléfono sus efectos.
 */
@UnstableApi
public final class EqualizerAudioProcessor extends BaseAudioProcessor {

    private EqualizerDsp dsp;
    private EqualizerDsp.Settings applied;
    private float[] frame;

    @Override
    protected AudioFormat onConfigure(AudioFormat format) {
        // Solo PCM de 16 bits (lo que entrega el reproductor normalmente). Queda siempre en la
        // cadena para poder activar o desactivar el ecualizador mientras suena la música.
        return format.encoding == C.ENCODING_PCM_16BIT ? format : AudioFormat.NOT_SET;
    }

    @Override
    public void queueInput(ByteBuffer input) {
        int frameBytes = inputAudioFormat.bytesPerFrame;
        int size = input.remaining() / frameBytes * frameBytes;
        if (size == 0) return;
        ByteBuffer output = replaceOutputBuffer(size);
        EqualizerDsp.Settings settings = EqualizerManager.getInstance().getSettings();

        if (!settings.enabled) {
            applied = null;
            dsp = null;
            int limit = input.limit();
            input.limit(input.position() + size);
            output.put(input);
            input.limit(limit);
        } else {
            if (dsp == null) {
                dsp = new EqualizerDsp(inputAudioFormat.sampleRate, inputAudioFormat.channelCount);
                frame = new float[inputAudioFormat.channelCount];
            }
            if (settings != applied) {
                dsp.apply(settings);
                applied = settings;
            }
            int end = input.position() + size;
            while (input.position() < end) {
                for (int ch = 0; ch < frame.length; ch++) frame[ch] = input.getShort();
                dsp.processFrame(frame);
                for (float sample : frame) {
                    output.putShort((short) Math.max(-32768, Math.min(32767, Math.round(sample))));
                }
            }
        }
        output.flip();
    }

    @Override
    protected void onFlush() {
        // Al saltar o cambiar de formato se empieza con los filtros limpios.
        dsp = null;
        applied = null;
    }
}
