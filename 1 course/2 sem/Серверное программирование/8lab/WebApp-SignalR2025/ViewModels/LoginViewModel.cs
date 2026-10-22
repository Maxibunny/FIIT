using System.ComponentModel.DataAnnotations;

namespace WebApp_SignalR2025.ViewModels;

public class LoginViewModel
{
    [Required(ErrorMessage = "Username is required")]
    public string Username { get; set; } = "";

    [Required(ErrorMessage = "Password is required")]
    public string Password { get; set; } = "";

    public string? ReturnUrl { get; set; }
}