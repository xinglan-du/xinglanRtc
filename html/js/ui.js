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
            player.style.width = "300px";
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
    const label = kind === "video" ? "视频" : "音频";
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

export function showLocalPreview(stream) {
    document.getElementById("localVideo").srcObject = stream;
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
