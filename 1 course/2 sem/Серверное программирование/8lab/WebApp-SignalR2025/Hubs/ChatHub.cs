using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.SignalR;
using Microsoft.EntityFrameworkCore;
using System.Security.Claims;
using WebApp_SignalR2025.Database;

namespace WebApp_SignalR2025.Hubs
{
    [Authorize]
    public class ChatHub : Hub
    {
        private readonly GreenswampContext _db;
        private readonly GroupAccessor _groupAccessor;
        private readonly GroupMessageStore _messageStore;

        public ChatHub(
            GreenswampContext db,
            GroupAccessor groupAccessor,
            GroupMessageStore messageStore)
        {
            _db = db;
            _groupAccessor = groupAccessor;
            _messageStore = messageStore;
        }

        public override async Task OnDisconnectedAsync(Exception? exception)
        {
            if (_groupAccessor.TryGetGroup(Context.ConnectionId, out var groupName) &&
                !string.IsNullOrWhiteSpace(groupName))
            {
                var user = await GetCurrentDbUser();

                if (user != null)
                {
                    await Clients.OthersInGroup(groupName).SendAsync("UserLeft", new
                    {
                        groupName,
                        user.UserId,
                        user.Username,
                        user.DisplayName,
                        avatarUrl = GetAvatar(user.AvatarUrl)
                    });
                }
            }

            _groupAccessor.Leave(Context.ConnectionId);

            await base.OnDisconnectedAsync(exception);
        }

        public async Task JoinGroup(string groupName)
        {
            if (string.IsNullOrWhiteSpace(groupName))
            {
                return;
            }

            groupName = NormalizeGroupName(groupName);

            if (_groupAccessor.TryGetGroup(Context.ConnectionId, out var oldGroup) &&
                !string.IsNullOrWhiteSpace(oldGroup) &&
                oldGroup != groupName)
            {
                await Groups.RemoveFromGroupAsync(Context.ConnectionId, oldGroup);
            }

            await Groups.AddToGroupAsync(Context.ConnectionId, groupName);
            _groupAccessor.Join(Context.ConnectionId, groupName);

            var user = await GetCurrentDbUser();

            if (user == null)
            {
                return;
            }

            var history = _messageStore.GetMessages(groupName);

            await Clients.Caller.SendAsync("GroupHistory", new
            {
                groupName,
                messages = history
            });

            await Clients.Caller.SendAsync("GroupJoined", new
            {
                groupName,
                user.UserId,
                user.Username,
                user.DisplayName,
                avatarUrl = GetAvatar(user.AvatarUrl)
            });

            await Clients.OthersInGroup(groupName).SendAsync("UserJoined", new
            {
                groupName,
                user.UserId,
                user.Username,
                user.DisplayName,
                avatarUrl = GetAvatar(user.AvatarUrl)
            });
        }

        public async Task SendMessage(string message)
        {
            if (string.IsNullOrWhiteSpace(message))
            {
                return;
            }

            if (!_groupAccessor.TryGetGroup(Context.ConnectionId, out var groupName) ||
                string.IsNullOrWhiteSpace(groupName))
            {
                throw new InvalidOperationException("User is not connected to a chat group.");
            }

            var user = await GetCurrentDbUser();

            if (user == null)
            {
                return;
            }

            var chatMessage = new GroupMessage
            {
                GroupName = groupName,
                UserId = user.UserId,
                Username = user.Username,
                DisplayName = user.DisplayName,
                AvatarUrl = GetAvatar(user.AvatarUrl),
                Message = message.Trim(),
                SentAt = DateTime.Now.ToString("HH:mm")
            };

            _messageStore.AddMessage(groupName, chatMessage);

            await Clients.Group(groupName).SendAsync("ReceiveMessage", chatMessage);
        }

        public async Task TypingNotification()
        {
            if (!_groupAccessor.TryGetGroup(Context.ConnectionId, out var groupName) ||
                string.IsNullOrWhiteSpace(groupName))
            {
                return;
            }

            var user = await GetCurrentDbUser();

            if (user == null)
            {
                return;
            }

            await Clients.OthersInGroup(groupName).SendAsync("UserTyping", new
            {
                groupName,
                user.UserId,
                user.Username,
                user.DisplayName
            });
        }

        private async Task<WebApp_SignalR2025.Models.User?> GetCurrentDbUser()
        {
            const string cacheKey = "current_db_user";

            if (Context.Items.TryGetValue(cacheKey, out var cached) &&
                cached is WebApp_SignalR2025.Models.User cachedUser)
            {
                return cachedUser;
            }

            var rawUserId = Context.User?.FindFirstValue(ClaimTypes.NameIdentifier);

            if (!int.TryParse(rawUserId, out var userId))
            {
                return null;
            }

            var user = await _db.Users
                .AsNoTracking()
                .FirstOrDefaultAsync(u => u.UserId == userId && u.IsActive);

            if (user != null)
            {
                Context.Items[cacheKey] = user;
            }

            return user;
        }

        private static string GetAvatar(string? avatarUrl)
        {
            return string.IsNullOrWhiteSpace(avatarUrl)
                ? "/favicon.ico"
                : avatarUrl;
        }

        private static string NormalizeGroupName(string groupName)
        {
            return groupName.Trim().ToLowerInvariant();
        }
    }
}