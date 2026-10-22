using Microsoft.AspNetCore.Identity;

namespace WebApp_SignalR2025.Models;

public class Auth : IdentityUser<int>
{
    public DateTime? LastLogin { get; set; }
    public string? ResetToken { get; set; }
    public DateTime? TokenExpiry { get; set; }

    public User User { get; set; } = null!;
}