/** 模拟视频支持的目标帧率档位，与页面下拉选项对应。 */
export const SIMULATED_VIDEO_FRAME_RATES = Object.freeze([15, 24, 25, 30, 60, 120, 144]);

/** 模拟视频分辨率档位，宽高单位为像素。 */
export const SIMULATED_VIDEO_RESOLUTIONS = Object.freeze({
    "180p": Object.freeze({width: 320, height: 180}),
    "360p": Object.freeze({width: 640, height: 360}),
    "480p": Object.freeze({width: 854, height: 480}),
    "720p": Object.freeze({width: 1280, height: 720}),
    "1080p": Object.freeze({width: 1920, height: 1080}),
    "1440p": Object.freeze({width: 2560, height: 1440}),
    "2160p": Object.freeze({width: 3840, height: 2160})
});

/** 真实设备与模拟媒体的采集、替换和资源释放。模拟模式不访问真实设备。 */
export function createMediaSources() {
    const resources = new Map();
    const pendingAudioContexts = new Set();
    let closed = false;

    function release(track) {
        const dispose = resources.get(track);
        resources.delete(track);
        track.stop();
        dispose?.();
    }

    async function acquire(kind, source, deviceId, frameRate, resolutionKey) {
        if (closed) {
            throw new Error("媒体源已关闭，请刷新页面重新连接");
        }
        let stream;
        let dispose = () => {};
        if (source === "simulated" && kind === "video") {
            if (!SIMULATED_VIDEO_FRAME_RATES.includes(frameRate)) {
                throw new Error("请选择支持的模拟视频帧率档位");
            }
            if (!Object.hasOwn(SIMULATED_VIDEO_RESOLUTIONS, resolutionKey)) {
                throw new Error("请选择支持的模拟视频分辨率档位");
            }
            const {width, height} = SIMULATED_VIDEO_RESOLUTIONS[resolutionKey];
            const canvas = document.createElement("canvas");
            canvas.width = width;
            canvas.height = height;
            const context = canvas.getContext("2d");
            // 按统一设计坐标绘图，让文字和动画随分辨率等比例缩放。
            context.setTransform(width / 640, 0, 0, height / 360, 0, 0);
            let frame = 0;
            function draw() {
                context.fillStyle = "#123a65";
                context.fillRect(0, 0, 640, 360);
                context.fillStyle = "#fff";
                context.font = "28px sans-serif";
                context.fillText("XinglanRtc 模拟视频", 24, 64);
                context.fillText(`${new Date().toLocaleTimeString()} · 帧 ${frame++}`, 24, 120);
                context.fillText(`${width} × ${height} · ${frameRate} fps`, 24, 174);
                context.fillStyle = "#38d9a9";
                context.fillRect((frame * 7) % 580, 230, 60, 60);
            }
            draw();
            stream = canvas.captureStream(frameRate);
            const timer = setInterval(draw, 1000 / frameRate);
            dispose = () => {
                clearInterval(timer);
                canvas.width = 0;
                canvas.height = 0;
            };
        } else if (source === "simulated" && kind === "audio") {
            const audioContext = new AudioContext();
            pendingAudioContexts.add(audioContext);
            try {
                // 仅连接媒体流目的端，不连接扬声器；订阅端收到后可播放合成音。
                await audioContext.resume();
                const oscillator = audioContext.createOscillator();
                const gain = audioContext.createGain();
                const destination = audioContext.createMediaStreamDestination();
                oscillator.frequency.value = 440;
                gain.gain.value = 0.03;
                oscillator.connect(gain).connect(destination);
                oscillator.start();
                stream = destination.stream;
                dispose = () => {
                    oscillator.stop();
                    oscillator.disconnect();
                    gain.disconnect();
                    audioContext.close().catch(error => console.warn("释放模拟音频失败", error));
                };
            } catch (error) {
                if (audioContext.state !== "closed") {
                    await audioContext.close();
                }
                throw error;
            } finally {
                pendingAudioContexts.delete(audioContext);
            }
        } else if (source === "device") {
            stream = await navigator.mediaDevices.getUserMedia({
                [kind]: deviceId ? {deviceId: {exact: deviceId}} : true
            });
        } else {
            throw new Error("不支持的媒体源");
        }
        const track = stream.getTracks()[0];
        resources.set(track, dispose);
        // 关闭可能发生在设备授权或 AudioContext.resume 等待期间。
        if (closed) {
            release(track);
            throw new Error("媒体源已关闭，请刷新页面重新连接");
        }
        return stream;
    }

    function close() {
        closed = true;
        // 若页面在音频恢复等待期间关闭，也要释放尚未交付给调用方的上下文。
        for (const audioContext of pendingAudioContexts) {
            audioContext.close().catch(error => console.warn("关闭待采集音频失败", error));
        }
        pendingAudioContexts.clear();
        for (const track of resources.keys()) {
            release(track);
        }
    }

    return {acquire, release, close};
}
