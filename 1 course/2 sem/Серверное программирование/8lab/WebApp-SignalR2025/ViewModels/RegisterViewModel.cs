using System.ComponentModel.DataAnnotations;

namespace WebApp_SignalR2025.ViewModels;

public class RegisterViewModel
{
    [Required(ErrorMessage = "Username is required")]
    [RegularExpression(@"^[a-zA-Z0-9_]{3,32}$", ErrorMessage = "Use 3-32 letters, numbers or underscore")]
    public string Username { get; set; } = "";

    [Required(ErrorMessage = "Display name is required")]
    public string DisplayName { get; set; } = "";

    [Required(ErrorMessage = "Password is required")]
    [MinLength(6, ErrorMessage = "Password must contain at least 6 characters")]
    public string Password { get; set; } = "";

    [Compare(nameof(Password), ErrorMessage = "Passwords do not match")]
    public string ConfirmPassword { get; set; } = "";

    public string? ReturnUrl { get; set; }
}