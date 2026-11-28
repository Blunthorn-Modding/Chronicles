package acoustics.mixin;

import acoustics.LoopbackCapture;
import de.maxhenkel.voicechat.voice.client.microphone.Microphone;
import de.maxhenkel.voicechat.voice.client.microphone.MicrophoneManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MicrophoneManager.class, remap = false)
public abstract class SilentMicrophoneMixin {
    @Inject(method = "createMicrophone", at = @At("HEAD"), cancellable = true)
    private static void acoustics$silence(CallbackInfoReturnable<Microphone> cir) {
        if (LoopbackCapture.enabled()) cir.setReturnValue(new Microphone() {
            private boolean open;
            private boolean started;
            @Override public void open() { open = true; }
            @Override public void start() { started = true; }
            @Override public void stop() { started = false; }
            @Override public void close() { started = false; open = false; }
            @Override public boolean isOpen() { return open; }
            @Override public boolean isStarted() { return started; }
            @Override public int available() { return 0; }
            @Override public short[] read() { return new short[0]; }
        });
    }
}
