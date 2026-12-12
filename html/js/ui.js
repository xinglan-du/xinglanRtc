/** 页面设备选择、本地预览和远端播放器。 */
export function showRemoteTrack(event) {
    if (event.track.kind === "video") {
        let stream;

        if (event.streams && event.streams.length > 0) {
            stream = event.streams[0];
        } else {
            stream = new MediaStream([event.track]);
        }

        const trackId = event.track.id;

        let wrapper = document.querySelector(
            `.video-wrapper[data-track-id="${trackId}"]`
        );

        if (!wrapper) {
            wrapper = document.createElement("div");
            wrapper.className = "video-wrapper";
            wrapper.dataset.trackId = trackId;

            const video = document.createElement("video");
            video.autoplay = true;
            video.playsInline = true;
            video.style.width = "300px";
            video.srcObject = stream;

            const info = document.createElement("div");
            info.className = "ssrc-info";
            info.innerText = "SSRC: -";

            wrapper.appendChild(video);
            wrapper.appendChild(info);

            document
                .getElementById("remoteVideosContainer")
                .appendChild(wrapper);
        }
    }

    if (event.track.kind === "audio") {
        const stream = event.streams[0] || new MediaStream([event.track]);
        const trackId = event.track.id;

        let wrapper = document.querySelector(
            `.audio-wrapper[data-track-id="${trackId}"]`
        );

        if (!wrapper) {
            wrapper = document.createElement("div");
            wrapper.className = "audio-wrapper";
            wrapper.dataset.trackId = trackId;

            const audio = document.createElement("audio");
            audio.autoplay = true;
            audio.controls = true;
            audio.srcObject = stream;

            wrapper.appendChild(audio);
            document
                .getElementById("remoteAudiosContainer")
                .appendChild(wrapper);
        }
    }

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
