import {loadDevices, selectedCameraId, selectedMicId, showLocalPreview, showPublishingState} from "./ui.js";

/** 管理本地轨道；停止发布保留 transceiver，恢复时沿用它的 MID。 */
export function createLocalMedia(peerConnection) {
    const transceivers = new Map();
    let closed = false;

    async function init() {
        // 仅用于取得设备名称，授权采集结束后立即释放摄像头。
        const stream = await navigator.mediaDevices.getUserMedia({video: true, audio: false});
        stream.getTracks().forEach(track => track.stop());
        await loadDevices();
    }

    async function publish(kind, deviceId) {
        const stream = await navigator.mediaDevices.getUserMedia({
            [kind]: deviceId ? {deviceId: {exact: deviceId}} : true
        });
        const newTrack = stream.getTracks()[0];
        let installed = false;
        try {
            let needsNegotiation = false;
            await peerConnection.updateMedia(async () => {
                if (closed) {
                    throw new Error("连接已关闭，请刷新页面重新连接");
                }
                let transceiver = transceivers.get(kind);
                if (!transceiver || transceiver.stopped) {
                    transceiver = peerConnection.getConnection().addTransceiver(newTrack, {direction: "sendonly"});
                    transceivers.set(kind, transceiver);
                    needsNegotiation = true;
                } else {
                    const previousTrack = transceiver.sender.track;
                    await transceiver.sender.replaceTrack(newTrack);
                    needsNegotiation = transceiver.direction !== "sendonly" || transceiver.mid === null;
                    transceiver.direction = "sendonly";
                    // 替换成功后再释放旧设备；失败时原轨道仍可继续使用。
                    if (previousTrack) {
                        previousTrack.stop();
                    }
                }
                installed = true;
                if (kind === "video") {
                    showLocalPreview(stream);
                }
            });
            if (needsNegotiation) {
                await peerConnection.sendOffer();
            }
            const transceiver = transceivers.get(kind);
            if (transceiver.currentDirection !== "sendonly" && transceiver.currentDirection !== "sendrecv") {
                // Answer 拒绝发布时释放采集，不把本地采集成功误报为发布成功。
                newTrack.stop();
                if (!transceiver.stopped && peerConnection.getConnection().signalingState !== "closed") {
                    await peerConnection.updateMedia(() => transceiver.sender.replaceTrack(null));
                    transceiver.direction = "inactive";
                }
                if (kind === "video") {
                    showLocalPreview(null);
                }
                showPublishingState(kind, false, transceiver.mid);
                throw new Error("服务端未接受该轨道的发布");
            }
            showPublishingState(kind, true, transceiver.mid);
            console.log("发布轨道", kind, "MID:", transceiver.mid);
        } finally {
            // 采集成功但未交给 sender 的轨道不能遗留设备占用。
            if (!installed) {
                stream.getTracks().forEach(track => track.stop());
            }
        }
    }

    async function stop(kind) {
        let changed = false;
        await peerConnection.updateMedia(async () => {
            const transceiver = transceivers.get(kind);
            if (!transceiver || transceiver.direction === "inactive") {
                return;
            }
            const previousTrack = transceiver.sender.track;
            await transceiver.sender.replaceTrack(null);
            // 不调用 transceiver.stop()，使原 MID 可以在下一次发布时继续使用。
            transceiver.direction = "inactive";
            if (previousTrack) {
                previousTrack.stop();
            }
            if (kind === "video") {
                showLocalPreview(null);
            }
            changed = true;
        });
        if (changed) {
            await peerConnection.sendOffer();
        }
        showPublishingState(kind, false, transceivers.get(kind)?.mid);
    }

    function close() {
        closed = true;
        for (const [kind, transceiver] of transceivers) {
            transceiver.sender.track?.stop();
            showPublishingState(kind, false, transceiver.mid);
        }
        showLocalPreview(null);
    }

    return {
        init, close,
        switchCamera: () => publish("video", selectedCameraId()),
        switchMic: () => publish("audio", selectedMicId()),
        stopCamera: () => stop("video"),
        stopMic: () => stop("audio")
    };
}
