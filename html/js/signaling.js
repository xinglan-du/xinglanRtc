/** WebSocket 连接及现有端点信令格式。 */
export function createSignaling({onOpen, onOffer, onAnswer}) {
    const wsPath = "ws://127.0.0.1:8080/xinglan";
    let socket;
    let nodeId;

    async function connect() {
        socket = new WebSocket(wsPath);

        socket.onopen = async function () {
            console.log("连接成功");
            await onOpen();
        };

        socket.onclose = function () {
            console.log("连接断开");
        };

        socket.onmessage = async function (event) {
            console.log("收到消息：", event.data);
            const jsonData = JSON.parse(event.data);

            if (jsonData.type === 0) { // 收到端点创建结果
                nodeId = jsonData.data.id;
                console.log("接收到创建node消息：", nodeId);
            } else if (jsonData.type === 1) {
                await handleNodeData(jsonData.data);
            }
        };

        socket.onerror = function (error) {
            console.log("连接错误:" + error.message);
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
        socket.send(JSON.stringify(msg));
    }

    function applyNode() {
        sendSignalMessage(0, {
            protocol: 'webrtc'
        });
    }

    return {
        connect,
        applyNode,
        sendDescription(description) {
            sendEndpointMessage(nodeId, {type: 1, data: description});
        }
    };
}
