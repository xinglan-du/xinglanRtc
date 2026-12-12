/** WebSocket 连接及现有端点信令格式。 */
export function createSignaling({onOpen, onOffer, onAnswer, onClose, onError}) {
    const wsPath = "ws://127.0.0.1:8080/xinglan";
    let socket;
    let nodeId;
    let nodeRequested = false;

    async function connect() {
        socket = new WebSocket(wsPath);

        socket.onopen = async function () {
            console.log("连接成功");
            try {
                await onOpen();
            } catch (error) {
                onError(error);
            }
        };

        socket.onclose = function () {
            console.log("连接断开");
            onClose();
        };

        socket.onmessage = async function (event) {
            try {
                console.log("收到消息：", event.data);
                const jsonData = JSON.parse(event.data);

                if (jsonData.type === 0) { // 收到端点创建结果
                    nodeId = jsonData.data.id;
                    console.log("接收到创建node消息：", nodeId);
                } else if (jsonData.type === 1) {
                    await handleNodeData(jsonData.data);
                }
            } catch (error) {
                onError(error);
            }
        };

        socket.onerror = function (error) {
            onError(new Error("信令连接出错，请检查服务是否启动"));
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
    }

    return {
        connect,
        applyNode,
        close() {
            socket?.close();
        },
        sendDescription(description) {
            if (!nodeId) {
                throw new Error("请先申请 node 节点");
            }
            sendEndpointMessage(nodeId, {type: 1, data: description});
        }
    };
}
