import {showRemoteTrack, showLocalSsrc, showRemoteSsrc, syncRemoteTracks} from "./ui.js";

/** WebRTC 连接、SDP 交换和 SSRC 调试。 */
export function createPeerConnection(sendDescription, onFatalError) {
    let pc;
    let operations = Promise.resolve();
    let pendingNegotiations = [];
    let activeNegotiations = [];
    let answerTimer;

    // SDP 操作串行执行，但等待 Answer 的 Promise 不占用队列，允许应答正常进入。
    function enqueue(operation) {
        const result = operations.then(operation);
        operations = result.catch(error => console.error("WebRTC 操作失败", error));
        return result;
    }

    function rejectNegotiations(error) {
        clearTimeout(answerTimer);
        [...activeNegotiations, ...pendingNegotiations].forEach(waiter => waiter.reject(error));
        activeNegotiations = [];
        pendingNegotiations = [];
    }

    function fail(error) {
        rejectNegotiations(error);
        pc?.close();
        syncRemoteTracks([]);
        onFatalError(error);
    }

    function close() {
        rejectNegotiations(new Error("WebRTC 连接已关闭，请刷新页面重新连接"));
        if (pc) {
            pc.close();
            syncRemoteTracks([]);
        }
    }

    async function flushNegotiation() {
        if (pc.signalingState !== "stable" || pendingNegotiations.length === 0) {
            return;
        }
        activeNegotiations = pendingNegotiations.splice(0);
        try {
            const offer = await pc.createOffer();
            await pc.setLocalDescription(offer);
            sendDescription({type: "offer", sdp: offer.sdp});
            // 没有协商轮次字段时，超时关闭连接，避免迟到 Answer 确认错误的一轮。
            answerTimer = setTimeout(() => {
                console.error("等待协商 Answer 超时，请刷新页面重新连接");
                fail(new Error("等待协商 Answer 超时，请刷新页面重新连接"));
            }, 30000);
        } catch (error) {
            fail(error);
            throw error;
        }
    }

    async function init() {
        pc = new RTCPeerConnection();

        // 处理 ICE candidate
        pc.onicecandidate = (event) => {
            if (event.candidate) {
                console.log('ICE candidate:', event.candidate.candidate);
            } else {
                console.log('All ICE candidates gathered');
            }
        };

        pc.ontrack = event => {
            // 占位媒体行没有发布流 MSID，收到实际流事件时才创建播放器。
            if (event.streams.length > 0) {
                showRemoteTrack(event);
            }
        };

        pc.oniceconnectionstatechange = () => {
            console.log("ICE state:", pc.iceConnectionState);
            if (pc.iceConnectionState === "connected") {
                console.log("ICE connected, DTLS will start automatically");
            }
        };

    }

    function setAnswer(answer) {
        return enqueue(async () => {
            if (pc.signalingState !== "have-local-offer") {
                console.warn("忽略没有对应本地 Offer 的 Answer");
                return;
            }
            try {
                await pc.setRemoteDescription(new RTCSessionDescription(answer));
                clearTimeout(answerTimer);
                syncRemoteTracks(pc.getTransceivers(), pc.remoteDescription);
                activeNegotiations.splice(0).forEach(waiter => waiter.resolve());
                await flushNegotiation();
            } catch (error) {
                fail(error);
                throw error;
            }
        });
    }

    function setOffer(offer) {
        return enqueue(async () => {
            try {
                if (pc.signalingState === "have-local-offer") {
                    // 服务端保留它的 Offer；浏览器回滚本轮，应用服务端 Offer 后再提交本地变化。
                    await pc.setLocalDescription({type: "rollback"});
                    clearTimeout(answerTimer);
                    pendingNegotiations.unshift(...activeNegotiations.splice(0));
                }
                await pc.setRemoteDescription(new RTCSessionDescription(offer));
                const answer = await pc.createAnswer();
                await pc.setLocalDescription(answer);
                sendDescription({type: "answer", sdp: answer.sdp});
                syncRemoteTracks(pc.getTransceivers(), pc.remoteDescription);
                await flushNegotiation();
            } catch (error) {
                fail(error);
                throw error;
            }
        });
    }

    async function printAllSSRC() {
        if (!pc) {
            return;
        }

        const stats = await pc.getStats();

        /** ===== 发送端 SSRC ===== */
        stats.forEach(report => {
            if (
                report.type === "outbound-rtp" &&
                report.kind === "video"
            ) {
                showLocalSsrc(report.ssrc);
                console.log("Send SSRC:", report.ssrc);
            }
        });

        for (const receiver of pc.getReceivers()) {
            if (!receiver.track || receiver.track.kind !== "video") {
                continue;
            }

            const receiverStats = await receiver.getStats();

            receiverStats.forEach(report => {
                if (report.type === "inbound-rtp") {
                    const trackId = receiver.track.id;

                    showRemoteSsrc(trackId, report.ssrc);

                    console.log(
                        "Recv SSRC:",
                        report.ssrc,
                        "Track:",
                        trackId
                    );
                }
            });
        }
    }

    async function createSDP() {
        // 1. 创建 RTCPeerConnection
        const pc = new RTCPeerConnection({
            iceServers: [
                {urls: "stun:stun.l.google.com:19302"}
            ]
        });

        // 2. 获取音频和视频
        const stream = await navigator.mediaDevices.getUserMedia({
            audio: true,
            video: true
        });

        try {
            // 3. 添加音视频轨道
            stream.getTracks().forEach(track => {
                pc.addTrack(track, stream);
            });

            // 4. 创建 Offer
            const offer = await pc.createOffer({
                offerToReceiveAudio: true,
                offerToReceiveVideo: true
            });

            // 5. 设置本地描述
            await pc.setLocalDescription(offer);

            // 6. 打印 SDP
            console.log("===== SDP BEGIN =====");
            console.log(pc.localDescription.sdp);
            console.log("===== SDP END =====");
        } finally {
            stream.getTracks().forEach(track => track.stop());
            pc.close();
        }
    }

    function sendOffer() {
        if (!pc || pc.signalingState === "closed") {
            return Promise.reject(new Error("WebRTC 连接已关闭，请刷新页面重新连接"));
        }
        const result = new Promise((resolve, reject) => {
            pendingNegotiations.push({resolve, reject});
        });
        enqueue(flushNegotiation).catch(rejectNegotiations);
        return result;
    }

    return {init, setOffer, setAnswer, printAllSSRC, createSDP, sendOffer, close,
        updateMedia: enqueue, getConnection: () => pc};
}
