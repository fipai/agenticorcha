
const messageList = document.getElementById("message-list");
const messageInput = document.getElementById("message-input");
const messageForm = document.getElementById("message-form");

messageForm.addEventListener("submit", e => {
    e.preventDefault();
    const messageText = messageInput.value.trim();
    if (!messageText) {
        return;
    }
    messageList.insertAdjacentHTML(
        "beforeend",
        `
    <div class="message user-message "><span class="content">${messageText}</span></div>
    `
    );
    messageList.scrollTop = messageList.scrollHeight;
    messageInput.value = "";
    const sender = $("#boId").val()+"_10086_0_0"
    sendMessageToRasa(sender,messageText);
});

function sendMessageToRasa(sender, messageText) {
    const url = "/api/rasa/v1/webhooks/rest/webhook";
    const data = { sender: sender,message: messageText };
    const xhr = new XMLHttpRequest();
    xhr.open("POST", url);
    xhr.setRequestHeader("Content-Type", "application/json;charset=UTF-8");
    xhr.onload = function () {
        if (xhr.status === 200) {
            let resArr = JSON.parse(xhr.responseText)["data"];
            resArr = Array.from(resArr);
            console.log("resArr",resArr)
            let botMessage = document.createElement('div'); //1、创建元素
            botMessage.setAttribute("class","message bot-message")
            resArr.forEach(res => {
                console.log(res)
                console.log(res.text)
                if (res.text) {
                    botMessage.insertAdjacentHTML(
                        "beforeend",
                        `
          <span class="content">${res.text}</span>
          `
                    );
                }
                if (res.image) {
                    botMessage.insertAdjacentHTML(
                        "beforeend",
                        `
          <img src="${res.image}"></img>
          `
                    );
                }
                if (res.buttons) {
                    res.buttons.forEach( item => {
                        botMessage.insertAdjacentHTML(
                            "beforeend",
                            `
          <div id="button-item" class="button-item"><span class="bot-button" data-payload="${item.payload}" data-sender="${sender}" onclick="sendMessageToRasa('${sender}', '${item.payload}')">${item.title}</span></div>
          `
                        );
                    });
                }
            });
            messageList.insertAdjacentElement(
                "beforeend",
                botMessage
            );
            messageList.scrollTop = messageList.scrollHeight;
        } else {
            console.error(xhr.statusText);
        }
    };
    xhr.onerror = function () {
        console.error(xhr.statusText);
    };
    xhr.send(JSON.stringify(data));
}