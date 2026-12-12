import {createSignaling} from "./signaling.js";
import {createPeerConnection} from "./peerConnection.js";
import {createLocalMedia} from "./localMedia.js";
import {createMediaStats} from "./mediaStats.js";
import {setMediaBusy, showError, updateMediaSource} from "./ui.js";

// 由入口连接各模块，避免模块之间互相持有或依赖全局变量。
const peerConnection = createPeerConnection(
    description => signaling.sendDescription(description),
    error => {
        showError(error);
        localMedia.close();
        mediaStats.stop();
        signaling.close();
    }
);
const localMedia = createLocalMedia(peerConnection);
const mediaStats = createMediaStats(peerConnection.getConnection);
const signaling = createSignaling({
    async onOpen() {
        await peerConnection.init();
        mediaStats.start();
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
        mediaStats.stop();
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

function closeSession() {
    localMedia.close();
    peerConnection.close();
    mediaStats.stop();
    signaling.close();
}

bindAction("applyNodeButton", signaling.applyNode);
bindAction("disconnectButton", closeSession);
bindAction("switchCameraButton", localMedia.switchCamera, true);
bindAction("stopCameraButton", localMedia.stopCamera, true);
bindAction("switchMicButton", localMedia.switchMic, true);
bindAction("stopMicButton", localMedia.stopMic, true);
bindAction("printSsrcButton", peerConnection.printAllSSRC);
bindAction("printSdpButton", peerConnection.createSDP);

document.getElementById("mediaSourceSelect").addEventListener("change", () => {
    updateMediaSource().catch(showError);
});
updateMediaSource().catch(showError);
window.addEventListener("load", signaling.connect);
window.addEventListener("pagehide", closeSession);
