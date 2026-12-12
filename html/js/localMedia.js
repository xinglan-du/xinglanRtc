import {loadDevices, selectedCameraId, selectedMicId, showLocalPreview} from "./ui.js";

/** 本地采集和发送轨道替换，保留现有每次切换后发送 Offer 的行为。 */
export function createLocalMedia(peerConnection) {
    let sendTransceiver = null;
    let audioTransceiver = null;

    async function init() {
        await navigator.mediaDevices.getUserMedia({video: true, audio: false});
        await loadDevices();
    }

    async function switchCamera() {
        const pc = peerConnection.getConnection();
        const cameraId = selectedCameraId();

        // 首次授权前设备编号可能为空，此时使用默认摄像头触发采集与授权。
        const newStream = await navigator.mediaDevices.getUserMedia({
            video: cameraId ? {deviceId: {exact: cameraId}} : true
        });
        const newTrack = newStream.getVideoTracks()[0];

        if (!sendTransceiver) {
            // 第一次创建 sendonly 的媒体行
            sendTransceiver = pc.addTransceiver(newTrack, {
                direction: "sendonly"
            });
            console.log("创建 sendonly m-line");
        } else {
            // 替换 sendonly 媒体行的视频轨道
            await sendTransceiver.sender.replaceTrack(newTrack);
            console.log("替换 sendonly m-line 轨道");
        }

        // 更新本地预览
        showLocalPreview(newStream);

        // 保持原有切换后主动协商的流程。
        const offer = await peerConnection.sendOffer();
        console.log("生成 offer:", offer);
    }

    async function switchMic() {
        const pc = peerConnection.getConnection();
        const micId = selectedMicId();

        // 首次授权前设备编号可能为空，此时使用默认麦克风触发采集与授权。
        const stream = await navigator.mediaDevices.getUserMedia({
            audio: micId ? {deviceId: {exact: micId}} : true
        });

        const newAudioTrack = stream.getAudioTracks()[0];

        if (!audioTransceiver) {
            audioTransceiver = pc.addTransceiver(newAudioTrack, {
                direction: "sendonly"
            });
            console.log("创建 audio sendonly m-line");
        } else {
            await audioTransceiver.sender.replaceTrack(newAudioTrack);
            console.log("替换 audio 轨道");
        }

        await peerConnection.sendOffer();
        console.log("音频 Offer 已发送");
    }

    return {init, switchCamera, switchMic};
}
