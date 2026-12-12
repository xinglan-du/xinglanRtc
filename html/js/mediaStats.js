/** 当前连接的只读诊断面板；按 SSRC 计算速率，关闭时停止采样。 */
export function createMediaStats(getConnection) {
    const container = document.getElementById("mediaDetails");
    const status = document.getElementById("mediaConnectionState");
    const updated = document.getElementById("mediaStatsUpdated");
    let timer;
    let generation = 0;
    let previous = new Map();
    let previousConnection;

    function text(tag, value, className = "") {
        const element = document.createElement(tag);
        element.textContent = value;
        element.className = className;
        return element;
    }

    function value(number, digits = 0) {
        return Number.isFinite(number) ? number.toLocaleString(undefined, {maximumFractionDigits: digits}) : "—";
    }

    function render(connection, stats) {
        status.textContent = `连接 ${connection.connectionState} · ICE ${connection.iceConnectionState} · 协商 ${connection.signalingState}`;
        updated.textContent = `每秒更新 · ${new Date().toLocaleTimeString()}`;
        const transceivers = connection.getTransceivers();
        const fragment = document.createDocumentFragment();
        const trackDetails = text("details", "", "track-details");
        trackDetails.open = container.querySelector("details")?.open ?? false;
        trackDetails.append(text("summary", `媒体轨道明细（${transceivers.length}）`));
        for (const transceiver of transceivers) {
            const track = transceiver.sender.track;
            const receiver = transceiver.receiver.track;
            const card = text("section", "", "track-card");
            card.append(text("strong", `MID ${transceiver.mid ?? "待协商"} · ${receiver.kind}`));
            card.append(text("div", `方向 ${transceiver.currentDirection ?? "待确认"} / 期望 ${transceiver.direction}`));
            card.append(text("div", `发送 ${track?.readyState ?? "无轨道"} · 接收 ${receiver.readyState}${receiver.muted ? "（muted）" : ""}`));
            const sendExtensions = transceiver.sender.getParameters().headerExtensions || [];
            const receiveExtensions = transceiver.receiver.getParameters().headerExtensions || [];
            const midIds = extensions => extensions.filter(extension => extension.uri.endsWith(":mid"))
                .map(extension => extension.id).join(", ") || "—";
            card.append(text("div", `MID 扩展 ID：发送 ${midIds(sendExtensions)} / 接收 ${midIds(receiveExtensions)}`));
            trackDetails.append(card);
        }

        fragment.append(text("h3", "RTP 收发"));
        const next = new Map();
        let streams = 0;
        for (const report of stats.values()) {
            if (report.type !== "inbound-rtp" && report.type !== "outbound-rtp") {
                continue;
            }
            const inbound = report.type === "inbound-rtp";
            const transceiver = transceivers.find(item => item.mid === report.mid);
            const direction = transceiver?.currentDirection;
            // getStats 可能保留已停用流的历史报告，不能把它们展示为活动流。
            if (transceiver && !(inbound ? ["recvonly", "sendrecv"] : ["sendonly", "sendrecv"]).includes(direction)) {
                continue;
            }
            const codec = stats.get(report.codecId);
            const bytes = inbound ? report.bytesReceived : report.bytesSent;
            const packets = inbound ? report.packetsReceived : report.packetsSent;
            const frames = inbound ? report.framesDecoded : report.framesEncoded;
            const key = `${report.type}:${report.ssrc}`;
            const last = previous.get(key);
            const seconds = last ? (report.timestamp - last.timestamp) / 1000 : 0;
            // SSRC 更换或计数回退时重新建立基线，不显示负速率或沿用旧流速率。
            const bitrate = seconds > 0 && bytes >= last.bytes ? (bytes - last.bytes) * 8 / seconds / 1000 : undefined;
            const fps = seconds > 0 && frames >= last.frames ? (frames - last.frames) / seconds : undefined;
            next.set(key, {timestamp: report.timestamp, bytes, frames});
            const card = text("section", "", "track-card");
            card.append(text("strong", `${inbound ? "接收" : "发送"} ${report.kind} · MID ${report.mid ?? "—"}`));
            card.append(text("div", `SSRC ${report.ssrc} · ${codec?.mimeType ?? "待确认"} / PT ${codec?.payloadType ?? "—"}`));
            card.append(text("div", `包 ${value(packets)} · 字节 ${value(bytes)} · ${value(bitrate, 1)} kbps`));
            if (report.kind === "video") {
                card.append(text("div", `${inbound ? "解码" : "编码"}帧 ${value(frames)} · ${value(fps, 1)} fps · ${value(report.frameWidth)} × ${value(report.frameHeight)}`));
            } else if (inbound) {
                card.append(text("div", `采样 ${value(report.totalSamplesReceived)} · 能量 ${value(report.totalAudioEnergy, 3)} · 电平 ${value(report.audioLevel, 3)}`));
            } else {
                const source = stats.get(report.mediaSourceId);
                card.append(text("div", `采集时长 ${value(source?.totalSamplesDuration, 1)} s · 能量 ${value(source?.totalAudioEnergy, 3)} · 电平 ${value(source?.audioLevel, 3)}`));
            }
            if (inbound) {
                card.append(text("div", `丢包 ${value(report.packetsLost)} · 抖动 ${value(report.jitter * 1000, 1)} ms`));
            }
            fragment.append(card);
            streams++;
        }
        previous = next;
        if (!streams) {
            fragment.append(text("p", "尚无活动 RTP 流。请申请节点并发布媒体。", "muted"));
        }
        const transport = [...stats.values()].find(report => report.type === "transport" && report.selectedCandidatePairId);
        const pair = stats.get(transport?.selectedCandidatePairId);
        if (pair) {
            fragment.append(text("p", `传输 ${pair.state} · RTT ${value(pair.currentRoundTripTime * 1000, 1)} ms`, "muted"));
        }
        fragment.append(trackDetails);
        container.replaceChildren(fragment);
    }

    async function sample(token) {
        const connection = getConnection();
        if (token !== generation) {
            return;
        }
        if (connection) {
            if (connection !== previousConnection) {
                previous.clear();
                previousConnection = connection;
            }
            try {
                const stats = await connection.getStats();
                if (token !== generation) {
                    return;
                }
                render(connection, stats);
            } catch (error) {
                if (token === generation) {
                    status.textContent = `统计不可用：${error.message}`;
                }
            }
        }
        // 等待本轮 getStats 完成再排下一轮，避免慢采样重叠或关闭后回写。
        if (token === generation) {
            timer = setTimeout(() => sample(token), 1000);
        }
    }

    function stop() {
        generation++;
        clearTimeout(timer);
        previous.clear();
        const connection = getConnection();
        status.textContent = connection ? `连接 ${connection.connectionState} · 统计已停止` : "尚未建立连接";
        updated.textContent = "最后一次采样快照";
    }

    function start() {
        stop();
        sample(generation);
    }

    return {start, stop};
}
