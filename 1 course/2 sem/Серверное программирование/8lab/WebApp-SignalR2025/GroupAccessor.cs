using System.Collections.Concurrent;

namespace WebApp_SignalR2025;

public sealed class GroupAccessor
{
    private readonly ConcurrentDictionary<string, string> _connectionGroups = new();

    public void Join(string connectionId, string groupName)
    {
        _connectionGroups.AddOrUpdate(connectionId, groupName, (_, _) => groupName);
    }

    public void Leave(string connectionId)
    {
        _connectionGroups.TryRemove(connectionId, out _);
    }

    public bool TryGetGroup(string connectionId, out string? groupName)
    {
        return _connectionGroups.TryGetValue(connectionId, out groupName);
    }
}