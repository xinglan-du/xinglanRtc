import {createMediaSources} from "./mediaSources.js";
import {selectedSimulatedVideoResolution, selectedSimulatedVideoFps, selectedMediaSource, selectedCameraId, selectedMicId, showLocalPreview, showPublishingState, showError} from "./ui.js";

/** 管理本地轨道；停止发布保留 transceiver，恢复时沿用它的 MID。 */
export function createLocalMedia(peerConnection) {
    const transceivers = new Map();
    const mediaSources = createMediaSources();
    let closed = false;

    async function publish(kind, acquire) {
        const connection = peerConnection.getConnection();
        // 首轮节点协商完成后才能添加发布轨道。
        if (!connection?.remoteDescription || connection.signalingState === "closed") {
            throw new Error("请先申请 node 节点并等待初始协商完成，再发布媒体");
        }
        const stream = await acquire();
        const newTrack = stream.getTracks()[0];
        if (kind === "screen") {
            // 延迟到达的结束事件只能清理它所属的采集轨道。
            newTrack.addEventListener("ended", () => {
                if (!closed) {
                    stop("screen", newTrack).catch(error => {
                        if (!closed) {
                            showError(error);
                        }
                    });
                }
            }, {once: true});
        }
        let installed = false;
        try {
            let needsNegotiation = false;
            await peerConnection.updateMedia(async () => {
                if (closed || newTrack.readyState === "ended") {
                    throw new Error("采集已结束或连接已关闭");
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
                        mediaSources.release(previousTrack);
                    }
                }
                installed = true;
                showLocalPreview(kind, stream);
            });
            if (needsNegotiation) {
                await peerConnection.sendOffer();
            }
            const transceiver = transceivers.get(kind);
            if (transceiver.sender.track !== newTrack || newTrack.readyState === "ended") {
                return;
            }
            if (transceiver.currentDirection !== "sendonly" && transceiver.currentDirection !== "sendrecv") {
                // Answer 拒绝发布时释放采集，不把本地采集成功误报为发布成功。
                mediaSources.release(newTrack);
                if (!transceiver.stopped && peerConnection.getConnection().signalingState !== "closed") {
                    await peerConnection.updateMedia(() => transceiver.sender.replaceTrack(null));
                    transceiver.direction = "inactive";
                }
                showLocalPreview(kind, null);
                showPublishingState(kind, false, transceiver.mid);
                throw new Error("服务端未接受该轨道的发布");
            }
            showPublishingState(kind, true, transceiver.mid);
            console.log("发布轨道", kind, "MID:", transceiver.mid);
        } finally {
            // 采集成功但未交给 sender 的轨道不能遗留设备占用。
            if (!installed) {
                stream.getTracks().forEach(track => mediaSources.release(track));
            }
        }
    }

    async function stop(kind, expectedTrack) {
        let changed = false;
        await peerConnection.updateMedia(async () => {
            const transceiver = transceivers.get(kind);
            if (!transceiver || transceiver.direction === "inactive"
                    || (expectedTrack && transceiver.sender.track !== expectedTrack)) {
                return;
            }
            const previousTrack = transceiver.sender.track;
            await transceiver.sender.replaceTrack(null);
            // 不调用 transceiver.stop()，使原 MID 可以在下一次发布时继续使用。
            transceiver.direction = "inactive";
            if (previousTrack) {
                mediaSources.release(previousTrack);
            }
            showLocalPreview(kind, null);
            showPublishingState(kind, false, transceiver.mid);
            changed = true;
        });
        if (changed) {
            await peerConnection.sendOffer();
        }
    }

    function close() {
        closed = true;
        for (const [kind, transceiver] of transceivers) {
            if (transceiver.sender.track) {
                mediaSources.release(transceiver.sender.track);
            }
            showPublishingState(kind, false, transceiver.mid);
            showLocalPreview(kind, null);
        }
        mediaSources.close();
    }

    function acquireDevice(kind, deviceId) {
        const source = selectedMediaSource();
        const simulatedVideo = kind === "video" && source === "simulated";
        return mediaSources.acquire(kind, source, deviceId,
            simulatedVideo ? selectedSimulatedVideoFps() : undefined,
            simulatedVideo ? selectedSimulatedVideoResolution() : undefined);
    }

    async function acquireScreen() {
        if (!navigator.mediaDevices?.getDisplayMedia) {
            throw new Error("当前浏览器或页面不支持屏幕共享");
        }
        return navigator.mediaDevices.getDisplayMedia({video: true, audio: false});
    }

    return {
        close,
        switchCamera: () => publish("video", () => acquireDevice("video", selectedCameraId())),
        switchMic: () => publish("audio", () => acquireDevice("audio", selectedMicId())),
        stopCamera: () => stop("video"),
        stopMic: () => stop("audio"),
        startScreen: () => publish("screen", acquireScreen),
        stopScreen: () => stop("screen")
    };
}
