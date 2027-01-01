package com.shineworld.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.DataChannel;
import org.webrtc.IceCandidate;
import org.webrtc.audio.JavaAudioDeviceModule;
import org.webrtc.MediaConstraints;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpReceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.StatsObserver;
import org.webrtc.StatsReport;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.VideoTrack;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Process-independent owner of native WebRTC audio resources.
 * The foreground call service owns this engine so PeerConnections and the
 * microphone are not tied to the WebView lifecycle.
 */
public final class NativeWebRtcEngine {
    public interface Callback { void success(String value); void error(String message); }
    public interface Events { void state(String peerId, String state); }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService serial = Executors.newSingleThreadExecutor();
    private final Map<String, PeerConnection> peers = new HashMap<>();
    private PeerConnectionFactory factory;
    private JavaAudioDeviceModule audioModule;
    private AudioSource audioSource;
    private AudioTrack audioTrack;
    private Events events;
    private boolean initialized;
    private boolean closed;

    public NativeWebRtcEngine(Context context, Events events) {
        this.app = context.getApplicationContext();
        this.events = events;
    }

    public void initialize(Callback callback) {
        serial.execute(() -> {
            try {
                if (closed) throw new IllegalStateException("Native call engine has been closed.");
                if (!initialized) {
                    PeerConnectionFactory.initialize(
                        PeerConnectionFactory.InitializationOptions.builder(app)
                            .setEnableInternalTracer(false).createInitializationOptions());
                    audioModule = JavaAudioDeviceModule.builder(app).createAudioDeviceModule();
                    factory = PeerConnectionFactory.builder()
                        .setAudioDeviceModule(audioModule)
                        .createPeerConnectionFactory();
                    audioSource = factory.createAudioSource(new MediaConstraints());
                    audioTrack = factory.createAudioTrack("shine-world-native-audio", audioSource);
                    audioTrack.setEnabled(true);
                    initialized = true;
                }
                main.post(() -> callback.success("ready"));
            } catch (Exception e) {
                main.post(() -> callback.error(message(e)));
            }
        });
    }

    public void createPeer(String peerId, String iceJson, Callback callback) {
        serial.execute(() -> {
            try {
                requireReady();
                PeerConnection existing = peers.get(peerId);
                if (existing != null) {
                    main.post(() -> callback.success("created"));
                    return;
                }
                PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(parseIce(iceJson));
                config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
                config.bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE;
                config.rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE;
                PeerConnection pc = factory.createPeerConnection(config, new PeerConnection.Observer() {
                    @Override public void onSignalingChange(PeerConnection.SignalingState state) {}
                    @Override public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
                        emit(peerId, state.name().toLowerCase());
                    }
                    @Override public void onStandardizedIceConnectionChange(PeerConnection.IceConnectionState state) {}
                    @Override public void onConnectionChange(PeerConnection.PeerConnectionState state) {
                        emit(peerId, state.name().toLowerCase());
                    }
                    @Override public void onIceConnectionReceivingChange(boolean receiving) {}
                    @Override public void onIceGatheringChange(PeerConnection.IceGatheringState state) {}
                    @Override public void onIceCandidate(IceCandidate candidate) {}
                    @Override public void onIceCandidatesRemoved(IceCandidate[] candidates) {}
                    @Override public void onAddStream(org.webrtc.MediaStream stream) {}
                    @Override public void onRemoveStream(org.webrtc.MediaStream stream) {}
                    @Override public void onDataChannel(DataChannel channel) {}
                    @Override public void onRenegotiationNeeded() {}
                    @Override public void onAddTrack(RtpReceiver receiver, org.webrtc.MediaStream[] streams) {}
                    @Override public void onTrack(org.webrtc.RtpTransceiver transceiver) {}
                });
                if (pc == null) throw new IllegalStateException("Could not create native WebRTC peer connection.");
                pc.addTrack(audioTrack, Collections.singletonList("shine-world-audio"));
                peers.put(peerId, pc);
                main.post(() -> callback.success("created"));
            } catch (Exception e) {
                main.post(() -> callback.error(message(e)));
            }
        });
    }

    public void createOffer(String peerId, Callback callback) { createDescription(peerId, true, callback); }
    public void createAnswer(String peerId, Callback callback) { createDescription(peerId, false, callback); }

    private void createDescription(String peerId, boolean offer, Callback callback) {
        serial.execute(() -> {
            try {
                PeerConnection pc = requirePeer(peerId);
                SdpObserver createObserver = new SdpObserver() {
                    @Override public void onCreateSuccess(SessionDescription description) {
                        pc.setLocalDescription(new SdpObserver() {
                            @Override public void onCreateSuccess(SessionDescription ignored) {}
                            @Override public void onSetSuccess() { waitForIce(peerId, pc, callback); }
                            @Override public void onCreateFailure(String error) { fail(callback, error); }
                            @Override public void onSetFailure(String error) { fail(callback, error); }
                        }, description);
                    }
                    @Override public void onSetSuccess() {}
                    @Override public void onCreateFailure(String error) { fail(callback, error); }
                    @Override public void onSetFailure(String error) { fail(callback, error); }
                };
                if (offer) pc.createOffer(createObserver, new MediaConstraints());
                else pc.createAnswer(createObserver, new MediaConstraints());
            } catch (Exception e) { fail(callback, message(e)); }
        });
    }

    private void waitForIce(String peerId, PeerConnection pc, Callback callback) {
        final long started = System.currentTimeMillis();
        final Runnable[] check = new Runnable[1];
        check[0] = () -> {
            if (closed || peers.get(peerId) != pc) { fail(callback, "Call ended while preparing audio."); return; }
            if (pc.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE
                    || System.currentTimeMillis() - started >= 12000) {
                SessionDescription local = pc.getLocalDescription();
                if (local == null) { fail(callback, "WebRTC did not create a local session description."); return; }
                try {
                    JSONObject result = new JSONObject();
                    result.put("type", local.type.canonicalForm());
                    result.put("sdp", local.description);
                    main.post(() -> callback.success(result.toString()));
                } catch (Exception e) { fail(callback, message(e)); }
                return;
            }
            main.postDelayed(check[0], 150);
        };
        main.post(check[0]);
    }

    public void setRemoteDescription(String peerId, String json, Callback callback) {
        serial.execute(() -> {
            try {
                PeerConnection pc = requirePeer(peerId);
                JSONObject value = new JSONObject(json);
                SessionDescription.Type type = SessionDescription.Type.fromCanonicalForm(value.getString("type"));
                SessionDescription description = new SessionDescription(type, value.getString("sdp"));
                pc.setRemoteDescription(new SdpObserver() {
                    @Override public void onCreateSuccess(SessionDescription ignored) {}
                    @Override public void onSetSuccess() { main.post(() -> callback.success("set")); }
                    @Override public void onCreateFailure(String error) { fail(callback, error); }
                    @Override public void onSetFailure(String error) { fail(callback, error); }
                }, description);
            } catch (Exception e) { fail(callback, message(e)); }
        });
    }

    public void getAudioLevel(String peerId, Callback callback) {
        serial.execute(() -> {
            try {
                PeerConnection pc = requirePeer(peerId);
                boolean requested = pc.getStats(new StatsObserver() {
                    @Override public void onComplete(StatsReport[] reports) {
                        double level = 0.0;
                        if (reports != null) for (StatsReport report : reports) {
                            if (!"ssrc".equals(report.type) && !"inbound-rtp".equals(report.type)) continue;
                            if (report.values == null) continue;
                            for (StatsReport.Value value : report.values) {
                                if (value == null || value.name == null || value.value == null) continue;
                                try {
                                    if ("audioLevel".equalsIgnoreCase(value.name)) {
                                        level = Math.max(level, Double.parseDouble(value.value));
                                    } else if ("googAudioOutputLevel".equalsIgnoreCase(value.name)) {
                                        level = Math.max(level, Math.min(1.0, Double.parseDouble(value.value) / 32768.0));
                                    }
                                } catch (NumberFormatException ignored) {}
                            }
                        }
                        try {
                            JSONObject result = new JSONObject();
                            result.put("audioLevel", level);
                            main.post(() -> callback.success(result.toString()));
                        } catch (Exception ex) { fail(callback, message(ex)); }
                    }
                }, null);
                if (!requested) fail(callback, "Native WebRTC audio statistics are unavailable.");
            } catch (Exception e) { fail(callback, message(e)); }
        });
    }

    public void setMicEnabled(boolean enabled) {
        serial.execute(() -> { if (audioTrack != null) audioTrack.setEnabled(enabled); });
    }

    public void closePeer(String peerId) {
        serial.execute(() -> {
            PeerConnection pc = peers.remove(peerId);
            if (pc != null) { try { pc.close(); } catch (Exception ignored) {} try { pc.dispose(); } catch (Exception ignored) {} }
        });
    }

    public void closeAll() {
        serial.execute(() -> {
            for (PeerConnection pc : peers.values()) {
                try { pc.close(); } catch (Exception ignored) {}
                try { pc.dispose(); } catch (Exception ignored) {}
            }
            peers.clear();
            if (audioTrack != null) { audioTrack.dispose(); audioTrack = null; }
            if (audioSource != null) { audioSource.dispose(); audioSource = null; }
        });
    }

    public void shutdown() {
        serial.execute(() -> {
            if (closed) return;
            closed = true;
            for (PeerConnection pc : peers.values()) {
                try { pc.close(); } catch (Exception ignored) {}
                try { pc.dispose(); } catch (Exception ignored) {}
            }
            peers.clear();
            if (audioTrack != null) { audioTrack.dispose(); audioTrack = null; }
            if (audioSource != null) { audioSource.dispose(); audioSource = null; }
            if (factory != null) { factory.dispose(); factory = null; }
            if (audioModule != null) { audioModule.release(); audioModule = null; }
            initialized = false;
        });
    }

    private PeerConnection requirePeer(String id) {
        PeerConnection pc = peers.get(id);
        if (pc == null) throw new IllegalStateException("Native WebRTC peer is not initialized: " + id);
        return pc;
    }
    private void requireReady() {
        if (!initialized || factory == null || audioTrack == null) throw new IllegalStateException("Native audio engine is not ready.");
    }
    private java.util.List<PeerConnection.IceServer> parseIce(String json) throws Exception {
        JSONArray list = new JSONArray(json == null || json.isEmpty() ? "[]" : json);
        java.util.List<PeerConnection.IceServer> result = new java.util.ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            Object urls = item.opt("urls");
            java.util.List<String> values = new java.util.ArrayList<>();
            if (urls instanceof JSONArray) {
                JSONArray a = (JSONArray) urls;
                for (int j = 0; j < a.length(); j++) values.add(a.getString(j));
            } else if (urls != null) values.add(String.valueOf(urls));
            if (values.isEmpty()) continue;
            PeerConnection.IceServer.Builder builder = PeerConnection.IceServer.builder(values);
            if (item.has("username")) builder.setUsername(item.optString("username"));
            if (item.has("credential")) builder.setPassword(item.optString("credential"));
            result.add(builder.createIceServer());
        }
        return result;
    }
    private void emit(String id, String state) { Events listener = events; if (listener != null) main.post(() -> listener.state(id, state)); }
    private void fail(Callback callback, String error) { main.post(() -> callback.error(error == null ? "Native WebRTC operation failed." : error)); }
    private static String message(Exception e) { return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
}
