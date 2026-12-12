import {createMediaSources} from "./mediaSources.js";
import {selectedSimulatedVideoResolution, selectedSimulatedVideoFps, selectedMediaSource, loadDevices, selectedCameraId, selectedMicId, showLocalPreview, showPublishingState} from "./ui.js";

/** 管理本地轨道；停止发布保留 transceiver，恢复时沿用它的 MID。 */
export function createLocalMedia(peerConnection) {
    const transceivers = new Map();
    const mediaSources = createMediaSources();
    let closed = false;

    async function init() {
        // 模拟模式不申请设备权限；真实设备仅在明确点击发布后采集。
        if (selectedMediaSource() === "device") {
            await loadDevices();
        }
    }

    async function publish(kind, deviceId) {
        const connection = peerConnection.getConnection();
        // 模拟采集立即返回，必须在创建 transceiver 前防止越过首轮节点协商。
        if (!connection?.remoteDescription || connection.signalingState === "closed") {
            throw new Error("请先申请 node 节点并等待初始协商完成，再发布媒体");
        }
        const source = selectedMediaSource();
        const frameRate = kind === "video" && source === "simulated" ? selectedSimulatedVideoFps() : undefined;
        const resolutionKey = kind === "video" && source === "simulated" ? selectedSimulatedVideoResolution() : undefined;
        const stream = await mediaSources.acquire(kind, source, deviceId, frameRate, resolutionKey);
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
                        mediaSources.release(previousTrack);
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
                mediaSources.release(newTrack);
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
                stream.getTracks().forEach(track => mediaSources.release(track));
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
                mediaSources.release(previousTrack);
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
            if (transceiver.sender.track) {
                mediaSources.release(transceiver.sender.track);
            }
            showPublishingState(kind, false, transceiver.mid);
        }
        mediaSources.close();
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
