/** WebSocket 连接及现有端点信令格式。 */
export function createSignaling({onOpen, onOffer, onAnswer, onClose, onError, onState, onNodeRequested}) {
    const wsPath = "ws://127.0.0.1:8080/xinglan";
    let socket;
    let nodeId;
    let nodeRequested = false;

    function connect() {
        if (socket) {
            return;
        }
        const connection = new WebSocket(wsPath);
        socket = connection;
        onState(WebSocket.CONNECTING);

        connection.onopen = () => {
            if (socket !== connection || connection.readyState !== WebSocket.OPEN) {
                return;
            }
            try {
                onOpen();
                onState(WebSocket.OPEN);
            } catch (error) {
                onError(error);
                close();
            }
        };

        connection.onclose = () => {
            if (socket !== connection) {
                return;
            }
            // 端点 ID 隶属当前 WebSocket，重连后必须重新申请。
            socket = undefined;
            nodeId = undefined;
            nodeRequested = false;
            onClose();
            onState(WebSocket.CLOSED);
        };

        connection.onmessage = async event => {
            if (socket !== connection || connection.readyState !== WebSocket.OPEN) {
                return;
            }
            try {
                const jsonData = JSON.parse(event.data);
                if (jsonData.type === 0) {
                    nodeId = jsonData.data.id;
                } else if (jsonData.type === 1) {
                    await handleNodeData(jsonData.data);
                }
            } catch (error) {
                if (socket === connection && connection.readyState === WebSocket.OPEN) {
                    onError(error);
                }
            }
        };

        connection.onerror = () => {
            if (socket === connection && connection.readyState !== WebSocket.CLOSING) {
                onError(new Error("信令连接出错，请检查服务是否启动"));
            }
        };
    }

    function close() {
        if (socket && socket.readyState < WebSocket.CLOSING) {
            onState(WebSocket.CLOSING);
            socket.close();
        }
    }

    async function handleNodeData(nodeData) {
        console.log("nodeData", nodeData);
        if (nodeData.data.type === 0) {
            await onOffer(nodeData.data.data);
        } else if (nodeData.data.type === 1) {
            await onAnswer(nodeData.data.data);
        }

    }

    function sendEndpointMessage(id, msg) {
        sendSignalMessage(1, {
            id: id,
            data: msg
        });
    }

    function sendSignalMessage(type, endpointMsg) {
        sendMessage({
            type: type,
            data: endpointMsg
        });
    }

    function sendMessage(msg) {
        if (!socket || socket.readyState !== WebSocket.OPEN) {
            throw new Error("信令尚未连接，请稍后重试");
        }
        socket.send(JSON.stringify(msg));
    }

    function applyNode() {
        if (nodeId || nodeRequested) {
            throw new Error("已申请端点，请使用现有端点发布媒体");
        }
        sendSignalMessage(0, {
            protocol: 'webrtc'
        });
        nodeRequested = true;
        onNodeRequested();
    }

    return {
        connect,
        applyNode,
        close,
        sendDescription(description) {
            if (!nodeId) {
                throw new Error("请先申请 node 节点");
            }
            sendEndpointMessage(nodeId, {type: 1, data: description});
        }
    };
}
