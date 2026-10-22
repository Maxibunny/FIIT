document.addEventListener("DOMContentLoaded", () => {
    const messageInput = document.getElementById("messageInput");
    const sendButton = document.getElementById("sendButton");
    const messagesContainer = document.getElementById("messages-container");
    const typingIndicator = document.getElementById("typingIndicator");
    const connectionStatus = document.getElementById("connectionStatus");
    const activeChatTitle = document.getElementById("activeChatTitle");
    const activeChatIcon = document.getElementById("activeChatIcon");
    const groupButtons = document.querySelectorAll(".chat-group-button");

    if (!messageInput || !sendButton || !messagesContainer) {
        console.error("Chat elements were not found.");
        return;
    }

    if (!window.signalR) {
        console.error("SignalR client library is not loaded.");
        return;
    }

    if (!window.currentChatUser) {
        console.error("window.currentChatUser is not defined.");
        return;
    }

    let currentGroupName = "super-chat";
    let currentGroupTitle = "SUPER CHAT";

    const groupIcons = {
        "super-chat": "🐸",
        "study-swamp": "📚",
        "events": "🔥"
    };

    const connection = new signalR.HubConnectionBuilder()
        .withUrl("/chats")
        .withAutomaticReconnect()
        .configureLogging(signalR.LogLevel.Information)
        .build();

    connection.on("GroupHistory", (payload) => {
        const groupName = normalizeGroupName(payload.groupName || payload.GroupName);

        if (groupName !== currentGroupName) {
            return;
        }

        clearChatMessages();

        const messages = payload.messages || payload.Messages || [];

        if (messages.length === 0) {
            appendSystemMessage("No messages in this chat yet.");
            return;
        }

        messages.forEach(message => {
            appendMessage(normalizeMessagePayload(message), isCurrentUserMessage(message));
        });
    });

    connection.on("ReceiveMessage", (payload) => {
        const normalized = normalizeMessagePayload(payload);

        if (normalized.groupName !== currentGroupName) {
            return;
        }

        appendMessage(normalized, normalized.userId === window.currentChatUser.userId);
    });

    connection.on("UserTyping", (payload) => {
        const groupName = normalizeGroupName(payload.groupName || payload.GroupName);

        if (groupName !== currentGroupName) {
            return;
        }

        showTypingIndicator(`${payload.displayName || payload.DisplayName} is typing...`);
    });

    connection.on("UserJoined", (payload) => {
        const groupName = normalizeGroupName(payload.groupName || payload.GroupName);

        if (groupName !== currentGroupName) {
            return;
        }

        appendSystemMessage(`${payload.displayName || payload.DisplayName} joined ${currentGroupTitle}`);
    });

    connection.on("UserLeft", (payload) => {
        const groupName = normalizeGroupName(payload.groupName || payload.GroupName);

        if (groupName !== currentGroupName) {
            return;
        }

        appendSystemMessage(`${payload.displayName || payload.DisplayName} left ${currentGroupTitle}`);
    });

    connection.on("GroupJoined", (payload) => {
        const groupName = normalizeGroupName(payload.groupName || payload.GroupName);

        if (groupName !== currentGroupName) {
            return;
        }

        appendSystemMessage(`You joined ${currentGroupTitle}`);
    });

    connection.onreconnecting(() => {
        setConnectionStatus(false, "Reconnecting...");
    });

    connection.onreconnected(async () => {
        setConnectionStatus(true, "Online");
        await joinGroup(currentGroupName, currentGroupTitle);
    });

    connection.onclose(() => {
        setConnectionStatus(false, "Disconnected");
    });

    async function start() {
        try {
            await connection.start();
            setConnectionStatus(true, "Online");
            await joinGroup(currentGroupName, currentGroupTitle);
        } catch (err) {
            console.error("SignalR connection error:", err);
            setConnectionStatus(false, "Disconnected");
            setTimeout(start, 3000);
        }
    }

    async function joinGroup(groupName, groupTitle) {
        if (connection.state !== signalR.HubConnectionState.Connected) {
            console.error("Cannot join group. SignalR state:", connection.state);
            return;
        }

        currentGroupName = normalizeGroupName(groupName);
        currentGroupTitle = groupTitle;

        if (activeChatTitle) {
            activeChatTitle.textContent = groupTitle;
        }

        if (activeChatIcon) {
            activeChatIcon.textContent = groupIcons[currentGroupName] || "🐸";
        }

        clearChatMessages();
        appendSystemMessage("Loading messages...");

        await connection.invoke("JoinGroup", currentGroupName);
    }

    async function sendMessage() {
        const message = messageInput.value.trim();

        if (!message) {
            return;
        }

        if (connection.state !== signalR.HubConnectionState.Connected) {
            console.error("SignalR is not connected. Current state:", connection.state);
            appendSystemMessage("Connection is not ready. Try again in a moment.");
            return;
        }

        try {
            await connection.invoke("SendMessage", message);
            messageInput.value = "";
        } catch (err) {
            console.error("SendMessage error:", err);
            appendSystemMessage("Message was not sent. Check Console for error.");
        }
    }

    sendButton.addEventListener("click", async () => {
        await sendMessage();
    });

    messageInput.addEventListener("keydown", async (event) => {
        if (event.key === "Enter") {
            event.preventDefault();
            await sendMessage();
        }
    });

    let typingTimeout;

    messageInput.addEventListener("input", async () => {
        if (connection.state !== signalR.HubConnectionState.Connected) {
            return;
        }

        try {
            await connection.invoke("TypingNotification");
        } catch (err) {
            console.error("TypingNotification error:", err);
        }

        clearTimeout(typingTimeout);

        typingTimeout = setTimeout(() => {
            if (typingIndicator) {
                typingIndicator.classList.add("hidden");
            }
        }, 1200);
    });

    groupButtons.forEach(button => {
        button.addEventListener("click", async () => {
            const groupName = button.dataset.groupName;
            const groupTitle = button.dataset.groupTitle;

            if (!groupName || !groupTitle) {
                return;
            }

            groupButtons.forEach(item => {
                item.classList.remove("bg-swamp-50");
                item.classList.add("bg-white");
            });

            button.classList.remove("bg-white");
            button.classList.add("bg-swamp-50");

            await joinGroup(groupName, groupTitle);
        });
    });

    function normalizeMessagePayload(payload) {
        return {
            groupName: normalizeGroupName(payload.groupName || payload.GroupName),
            userId: payload.userId || payload.UserId,
            username: payload.username || payload.Username,
            displayName: payload.displayName || payload.DisplayName,
            avatarUrl: payload.avatarUrl || payload.AvatarUrl || "/favicon.ico",
            message: payload.message || payload.Message || "",
            sentAt: payload.sentAt || payload.SentAt || ""
        };
    }

    function isCurrentUserMessage(payload) {
        const userId = payload.userId || payload.UserId;
        return userId === window.currentChatUser.userId;
    }

    function appendMessage(payload, isSent) {
        const wrapper = document.createElement("div");
        wrapper.className = `flex items-start gap-2 ${isSent ? "justify-end" : "justify-start"}`;

        const avatar = document.createElement("img");
        avatar.src = payload.avatarUrl || "/favicon.ico";
        avatar.alt = payload.displayName || "User";
        avatar.className = `w-9 h-9 rounded-full object-cover ${isSent ? "order-2" : ""}`;

        const bubbleWrap = document.createElement("div");
        bubbleWrap.className = `max-w-[70%] ${isSent ? "text-right" : ""}`;

        const bubble = document.createElement("div");
        bubble.className = isSent
            ? "bg-swamp-600 text-white p-3 rounded-2xl shadow-sm"
            : "bg-white text-swamp-900 p-3 rounded-2xl shadow-sm";

        const name = document.createElement("div");
        name.className = isSent
            ? "font-semibold text-sm text-swamp-100 mb-1"
            : "font-semibold text-sm text-swamp-700 mb-1";
        name.textContent = payload.displayName || payload.username || "User";

        const text = document.createElement("p");
        text.textContent = payload.message || "";

        const time = document.createElement("div");
        time.className = "text-xs text-swamp-500 mt-1";
        time.textContent = payload.sentAt || "";

        bubble.appendChild(name);
        bubble.appendChild(text);
        bubbleWrap.appendChild(bubble);
        bubbleWrap.appendChild(time);

        wrapper.appendChild(avatar);
        wrapper.appendChild(bubbleWrap);

        messagesContainer.appendChild(wrapper);
        messagesContainer.scrollTop = messagesContainer.scrollHeight;
    }

    function appendSystemMessage(text) {
        const item = document.createElement("div");
        item.className = "text-center text-xs text-swamp-500";
        item.textContent = text;

        messagesContainer.appendChild(item);
        messagesContainer.scrollTop = messagesContainer.scrollHeight;
    }

    function showTypingIndicator(text) {
        if (!typingIndicator) {
            return;
        }

        typingIndicator.textContent = text;
        typingIndicator.classList.remove("hidden");

        setTimeout(() => {
            typingIndicator.classList.add("hidden");
        }, 1200);
    }

    function clearChatMessages() {
        messagesContainer.innerHTML = "";
    }

    function setConnectionStatus(isConnected, text) {
        if (!connectionStatus) {
            return;
        }

        connectionStatus.textContent = text;

        if (isConnected) {
            connectionStatus.className = "bg-swamp-100 text-swamp-700 px-3 py-1 rounded-full text-sm font-semibold";
        } else {
            connectionStatus.className = "bg-red-100 text-red-700 px-3 py-1 rounded-full text-sm font-semibold";
        }
    }

    function normalizeGroupName(groupName) {
        return (groupName || "").trim().toLowerCase();
    }

    start();
});