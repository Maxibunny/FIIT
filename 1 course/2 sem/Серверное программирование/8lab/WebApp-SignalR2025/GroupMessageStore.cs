using System.Collections.Concurrent;

namespace WebApp_SignalR2025;

public sealed class GroupMessageStore
{
    private readonly ConcurrentDictionary<string, List<GroupMessage>> _messages = new();

    public void AddMessage(string groupName, GroupMessage message)
    {
        var list = _messages.GetOrAdd(groupName, _ => new List<GroupMessage>());

        lock (list)
        {
            list.Add(message);

            // Чтобы память не разрасталась бесконечно.
            if (list.Count > 100)
            {
                list.RemoveAt(0);
            }
        }
    }

    public IReadOnlyList<GroupMessage> GetMessages(string groupName)
    {
        if (!_messages.TryGetValue(groupName, out var list))
        {
            return Array.Empty<GroupMessage>();
        }

        lock (list)
        {
            return list.ToList();
        }
    }
}