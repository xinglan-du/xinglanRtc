import {showRemoteTrack, showLocalSsrc, showRemoteSsrc} from "./ui.js";

/** WebRTC 连接、SDP 交换和 SSRC 调试。 */
export function createPeerConnection(sendDescription) {
    let pc;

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

        pc.ontrack = showRemoteTrack;

        pc.oniceconnectionstatechange = () => {
            console.log("ICE state:", pc.iceConnectionState);
            if (pc.iceConnectionState === "connected") {
                console.log("ICE connected, DTLS will start automatically");
            }
        };

    }

    async function setAnswer(answer) {
        console.log("接收到answer:", answer);
        await pc.setRemoteDescription(new RTCSessionDescription(answer));
    }

    async function setOffer(offer) {
        console.log("接收到offer:", offer);
        // 设置远端 SDP
        await pc.setRemoteDescription(new RTCSessionDescription(offer));
        console.log("设置成功，生成answer:");
        // 创建 answer
        const answer = await pc.createAnswer();
        await pc.setLocalDescription(answer);

        console.log("发送 answer:", answer);

        sendDescription({type: 'answer', sdp: answer.sdp});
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
    }

    async function sendOffer() {
        const offer = await pc.createOffer();
        await pc.setLocalDescription(offer);
        sendDescription({type: 'offer', sdp: offer.sdp});
        return offer;
    }

    return {init, setOffer, setAnswer, printAllSSRC, createSDP, sendOffer,
        getConnection: () => pc};
}
