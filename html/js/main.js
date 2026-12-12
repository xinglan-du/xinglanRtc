import {createSignaling} from "./signaling.js";
import {createPeerConnection} from "./peerConnection.js";
import {createLocalMedia} from "./localMedia.js";
import {createMediaStats} from "./mediaStats.js";
import {setMediaBusy, showError, updateMediaSource} from "./ui.js";

let session;
const mediaStats = createMediaStats(() => session?.peerConnection.getConnection());

const signaling = createSignaling({
    onOpen() {
        const peerConnection = createPeerConnection(
            description => signaling.sendDescription(description),
            error => {
                if (session?.peerConnection === peerConnection) {
                    closeSession();
                    showError(error);
                }
            }
        );
        peerConnection.init();
        // 每次重连都建立独立的协商队列和媒体资源。
        session = {peerConnection, localMedia: createLocalMedia(peerConnection)};
        mediaStats.start();
    },
    onOffer: offer => session?.peerConnection.setOffer(offer),
    onAnswer: answer => session?.peerConnection.setAnswer(answer),
    onClose: releaseSession,
    onError: showError,
    onState: showSignalingState,
    onNodeRequested() {
        document.getElementById("applyNodeButton").disabled = true;
    }
});

function showSignalingState(state) {
    const labels = ["正在连接信令…", "信令已连接", "正在断开信令…", "信令未连接"];
    document.getElementById("signalingState").textContent = labels[state];
    document.getElementById("connectButton").disabled = state !== WebSocket.CLOSED;
    document.getElementById("applyNodeButton").disabled = state !== WebSocket.OPEN;
    document.getElementById("disconnectButton").disabled = state >= WebSocket.CLOSING;
}

function bindAction(id, action, mediaAction = false) {
    document.getElementById(id).addEventListener("click", async () => {
        const actionSession = session;
        if (mediaAction) {
            setMediaBusy(true);
        }
        let failure;
        try {
            await action();
        } catch (error) {
            failure = error;
        } finally {
            if (mediaAction && actionSession === session) {
                setMediaBusy(false);
            }
            if (failure && (!mediaAction || actionSession === session)) {
                showError(failure);
            }
        }
    });
}

function releaseSession() {
    if (!session) {
        return;
    }
    session.localMedia.close();
    session.peerConnection.close();
    mediaStats.stop();
    session = undefined;
    setMediaBusy(false);
}

function closeSession() {
    releaseSession();
    signaling.close();
}

function runMediaAction(action) {
    if (!session) {
        throw new Error("请先连接信令并申请节点");
    }
    return session.localMedia[action]();
}

bindAction("connectButton", () => {
    document.getElementById("operationStatus").textContent = "";
    signaling.connect();
});
bindAction("applyNodeButton", signaling.applyNode);
bindAction("disconnectButton", closeSession);
bindAction("switchCameraButton", () => runMediaAction("switchCamera"), true);
bindAction("stopCameraButton", () => runMediaAction("stopCamera"), true);
bindAction("switchMicButton", () => runMediaAction("switchMic"), true);
bindAction("stopMicButton", () => runMediaAction("stopMic"), true);
bindAction("startScreenButton", () => runMediaAction("startScreen"), true);
bindAction("stopScreenButton", () => runMediaAction("stopScreen"), true);
bindAction("printSsrcButton", () => session?.peerConnection.printAllSSRC());
bindAction("printSdpButton", () => session?.peerConnection.createSDP());

document.getElementById("mediaSourceSelect").addEventListener("change", () => {
    updateMediaSource().catch(showError);
});
updateMediaSource().catch(showError);
window.addEventListener("pagehide", closeSession);
