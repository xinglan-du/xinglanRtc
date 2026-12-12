import {createSignaling} from "./signaling.js";
import {createPeerConnection} from "./peerConnection.js";
import {createLocalMedia} from "./localMedia.js";
import {setMediaBusy, showError} from "./ui.js";

// 由入口连接各模块，避免模块之间互相持有或依赖全局变量。
const peerConnection = createPeerConnection(
    description => signaling.sendDescription(description),
    error => {
        showError(error);
        localMedia.close();
        signaling.close();
    }
);
const localMedia = createLocalMedia(peerConnection);
const signaling = createSignaling({
    async onOpen() {
        await peerConnection.init();
        try {
            await localMedia.init();
        } catch (error) {
            showError(error);
        }
    },
    onOffer: peerConnection.setOffer,
    onAnswer: peerConnection.setAnswer,
    onClose() {
        peerConnection.close();
        localMedia.close();
    },
    onError: showError
});

function bindAction(id, action, mediaAction = false) {
    document.getElementById(id).addEventListener("click", async () => {
        if (mediaAction) {
            setMediaBusy(true);
        }
        let failure;
        try {
            await action();
        } catch (error) {
            failure = error;
        } finally {
            if (mediaAction) {
                setMediaBusy(false);
            }
            if (failure) {
                showError(failure);
            }
        }
    });
}

bindAction("applyNodeButton", signaling.applyNode);
bindAction("switchCameraButton", localMedia.switchCamera, true);
bindAction("stopCameraButton", localMedia.stopCamera, true);
bindAction("switchMicButton", localMedia.switchMic, true);
bindAction("stopMicButton", localMedia.stopMic, true);
bindAction("printSsrcButton", peerConnection.printAllSSRC);
bindAction("printSdpButton", peerConnection.createSDP);

window.addEventListener("load", signaling.connect);
window.addEventListener("pagehide", () => {
    localMedia.close();
    peerConnection.close();
    signaling.close();
});
