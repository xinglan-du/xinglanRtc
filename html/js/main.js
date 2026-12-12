import {createSignaling} from "./signaling.js";
import {createPeerConnection} from "./peerConnection.js";
import {createLocalMedia} from "./localMedia.js";

// 由入口连接各模块，避免模块之间互相持有或依赖全局变量。
const peerConnection = createPeerConnection(description => signaling.sendDescription(description));
const localMedia = createLocalMedia(peerConnection);
const signaling = createSignaling({
    async onOpen() {
        await peerConnection.init();
        await localMedia.init();
    },
    onOffer: peerConnection.setOffer,
    onAnswer: peerConnection.setAnswer
});

document.getElementById("applyNodeButton").addEventListener("click", signaling.applyNode);
document.getElementById("switchCameraButton").addEventListener("click", localMedia.switchCamera);
document.getElementById("printSsrcButton").addEventListener("click", peerConnection.printAllSSRC);
document.getElementById("printSdpButton").addEventListener("click", peerConnection.createSDP);
document.getElementById("switchMicButton").addEventListener("click", localMedia.switchMic);

window.addEventListener("load", signaling.connect);
