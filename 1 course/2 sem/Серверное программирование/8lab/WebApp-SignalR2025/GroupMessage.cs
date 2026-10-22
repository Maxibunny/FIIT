namespace WebApp_SignalR2025;

public class GroupMessage
{
    public string GroupName { get; set; } = "";
    public int UserId { get; set; }
    public string Username { get; set; } = "";
    public string DisplayName { get; set; } = "";
    public string AvatarUrl { get; set; } = "";
    public string Message { get; set; } = "";
    public string SentAt { get; set; } = "";
}