import {SIMULATED_VIDEO_FRAME_RATES, SIMULATED_VIDEO_RESOLUTIONS} from "./mediaSources.js";

/** 页面设备选择、本地预览和远端播放器。 */
export function showRemoteTrack(event) {
    const track = event.track;
    const trackId = track.id;
    const kind = track.kind;
    const containerId = kind === "video" ? "remoteVideosContainer" : "remoteAudiosContainer";
    let wrapper = document.querySelector(`.${kind}-wrapper[data-track-id="${trackId}"]`);
    const stream = event.streams?.[0] || new MediaStream([track]);
    if (!wrapper) {
        wrapper = document.createElement("div");
        wrapper.className = `${kind}-wrapper`;
        wrapper.dataset.trackId = trackId;
        const player = document.createElement(kind);
        player.autoplay = true;
        if (kind === "video") {
            player.playsInline = true;
        } else {
            player.controls = true;
        }
        wrapper.appendChild(player);
        if (kind === "video") {
            const info = document.createElement("div");
            info.className = "ssrc-info";
            info.innerText = "SSRC: -";
            wrapper.appendChild(info);
        }
        document.getElementById(containerId).appendChild(wrapper);
    }
    const player = wrapper.querySelector(kind);
    // 其他轨道重新协商时保留已有播放器的流，避免音视频被无谓重载。
    if (!player.srcObject?.getTracks().includes(track)) {
        player.srcObject = stream;
    }
}

// 以协商方向判断停止订阅；不把临时静音或网络抖动当成永久停止。
export function syncRemoteTracks(transceivers, remoteDescription) {
    const publishedMids = new Set();
    for (const section of (remoteDescription?.sdp || "").split(/(?=^m=)/m)) {
        const mid = section.match(/^a=mid:(.+)$/m)?.[1].trim();
        if (mid && /^a=(msid:|ssrc:)/m.test(section)) {
            publishedMids.add(mid);
        }
    }
    const activeTrackIds = new Set();
    for (const transceiver of transceivers) {
        if (publishedMids.has(transceiver.mid)
                && (transceiver.currentDirection === "recvonly" || transceiver.currentDirection === "sendrecv")) {
            const track = transceiver.receiver.track;
            activeTrackIds.add(track.id);
            showRemoteTrack({track, streams: []});
        }
    }
    for (const wrapper of document.querySelectorAll("#remoteVideosContainer .video-wrapper, #remoteAudiosContainer .audio-wrapper")) {
        if (!activeTrackIds.has(wrapper.dataset.trackId)) {
            wrapper.querySelector("video, audio").srcObject = null;
            wrapper.remove();
        }
    }
}

export function showPublishingState(kind, publishing, mid) {
    const label = {video: "视频", audio: "音频", screen: "屏幕共享"}[kind];
    document.getElementById(`${kind}PublishingState`).textContent =
        `${label}：${publishing ? "发布中" : "未发布"}${mid == null ? "" : `（MID ${mid}）`}`;
}

export function showError(error) {
    console.error(error);
    document.getElementById("operationStatus").textContent = error.message || String(error);
}

export function setMediaBusy(busy) {
    document.querySelectorAll("[data-media-action]").forEach(button => button.disabled = busy);
    document.getElementById("operationStatus").textContent = busy ? "正在处理，请稍候…" : "";
}

export function showLocalPreview(kind, stream) {
    if (kind === "audio") {
        return;
    }
    const localVideo = document.getElementById(kind === "screen" ? "localScreen" : "localVideo");
    localVideo.srcObject = stream;
    localVideo.hidden = !stream;
    if (kind === "screen") {
        localVideo.parentElement.hidden = !stream;
    }
}

export function selectedCameraId() {
    return document.getElementById("cameraSelect").value;
}

export function selectedMicId() {
    return document.getElementById("micSelect").value;
}

export async function loadDevices() {
    const devices = await navigator.mediaDevices.enumerateDevices();

    const cameraSelect = document.getElementById("cameraSelect");
    const micSelect = document.getElementById("micSelect");

    cameraSelect.innerHTML = "";
    micSelect.innerHTML = "";

    devices.forEach(d => {
        if (d.kind === "videoinput") {
            const opt = document.createElement("option");
            opt.value = d.deviceId;
            opt.text = d.label || `摄像头 ${cameraSelect.length + 1}`;
            cameraSelect.appendChild(opt);
        }

        if (d.kind === "audioinput") {
            const opt = document.createElement("option");
            opt.value = d.deviceId;
            opt.text = d.label || `麦克风 ${micSelect.length + 1}`;
            micSelect.appendChild(opt);
        }
    });
}

export async function loadCameras() {
    const devices = await navigator.mediaDevices.enumerateDevices();
    const cameraSelect = document.getElementById("cameraSelect");

    cameraSelect.innerHTML = "";
    devices
        .filter(d => d.kind === "videoinput")
        .forEach(d => {
            const opt = document.createElement("option");
            opt.value = d.deviceId;
            opt.text = d.label || `摄像头${cameraSelect.length + 1}`;
            cameraSelect.appendChild(opt);
        });
}

export function showLocalSsrc(ssrc) {
    const info = document.getElementById("localSSRCInfo");
    if (info) {
        info.innerText = `Send SSRC: ${ssrc}`;
    }
}

export function showRemoteSsrc(trackId, ssrc) {
    const wrapper = document.querySelector(`.video-wrapper[data-track-id="${trackId}"]`);
    if (wrapper) {
        wrapper.querySelector(".ssrc-info").innerText = `Recv SSRC: ${ssrc}`;
    }
}

/** 返回下一次发布或替换所使用的媒体源。 */
export function selectedMediaSource() {
    return document.getElementById("mediaSourceSelect").value;
}

/** 更新媒体源提示；切换选择不会自动中断正在发布的轨道。 */
export async function updateMediaSource() {
    const simulated = selectedMediaSource() === "simulated";
    document.getElementById("deviceSelectors").hidden = simulated;
    document.getElementById("simulatedVideoSettings").hidden = !simulated;
    document.getElementById("cameraSelect").disabled = simulated;
    document.getElementById("micSelect").disabled = simulated;
    document.getElementById("mediaSourceHint").textContent = simulated
        ? "模拟视频 + 440 Hz 合成音，不采集真实设备。选择后点击发布或切换按钮生效。"
        : "点击发布后申请对应设备权限。选择后点击发布或切换按钮生效。";
    if (!simulated) {
        await loadDevices();
    }
}

/** 读取模拟视频下拉框的目标帧率，仅接受已支持的档位。 */
export function selectedSimulatedVideoFps() {
    const frameRate = Number(document.getElementById("simulatedVideoFps").value);
    if (!SIMULATED_VIDEO_FRAME_RATES.includes(frameRate)) {
        throw new Error("请选择支持的模拟视频帧率档位");
    }
    return frameRate;
}

/** 读取模拟视频分辨率档位，避免无效设置进入采集流程。 */
export function selectedSimulatedVideoResolution() {
    const resolutionKey = document.getElementById("simulatedVideoResolution").value;
    if (!Object.hasOwn(SIMULATED_VIDEO_RESOLUTIONS, resolutionKey)) {
        throw new Error("请选择支持的模拟视频分辨率档位");
    }
    return resolutionKey;
}
