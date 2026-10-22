using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.Cookies;
using Microsoft.AspNetCore.Identity;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using System.Security.Claims;
using WebApp_SignalR2025.Database;
using WebApp_SignalR2025.Models;
using WebApp_SignalR2025.ViewModels;

namespace WebApp_SignalR2025.Controllers;

[Route("account")]
public class AccountController : Controller
{
    private readonly GreenswampContext _db;
    private readonly PasswordHasher<Auth> _passwordHasher = new();

    public AccountController(GreenswampContext db)
    {
        _db = db;
    }

    [HttpGet("login")]
    public IActionResult Login(string? returnUrl = null)
    {
        if (User.Identity?.IsAuthenticated == true)
        {
            return Redirect(returnUrl ?? "/");
        }

        return View(new LoginViewModel
        {
            ReturnUrl = returnUrl
        });
    }

    [HttpPost("login")]
    public async Task<IActionResult> Login(LoginViewModel model)
    {
        if (!ModelState.IsValid)
        {
            return View(model);
        }

        var normalizedUsername = model.Username.Trim().ToUpperInvariant();

        var auth = await _db.Auths
            .Include(a => a.User)
            .FirstOrDefaultAsync(a =>
                a.NormalizedUserName == normalizedUsername ||
                a.User.Username.ToUpper() == normalizedUsername);

        if (auth == null || auth.User.IsActive == false || string.IsNullOrWhiteSpace(auth.PasswordHash))
        {
            ModelState.AddModelError("", "Invalid username or password");
            return View(model);
        }

        var result = _passwordHasher.VerifyHashedPassword(auth, auth.PasswordHash, model.Password);

        if (result == PasswordVerificationResult.Failed)
        {
            ModelState.AddModelError("", "Invalid username or password");
            return View(model);
        }

        auth.LastLogin = DateTime.Now;
        await _db.SaveChangesAsync();

        await SignInUser(auth.User);

        return Redirect(model.ReturnUrl ?? "/");
    }

    [HttpGet("register")]
    public IActionResult Register(string? returnUrl = null)
    {
        if (User.Identity?.IsAuthenticated == true)
        {
            return Redirect(returnUrl ?? "/");
        }

        return View(new RegisterViewModel
        {
            ReturnUrl = returnUrl
        });
    }

    [HttpPost("register")]
    public async Task<IActionResult> Register(RegisterViewModel model)
    {
        if (!ModelState.IsValid)
        {
            return View(model);
        }

        var username = model.Username.Trim();
        var normalizedUsername = username.ToUpperInvariant();

        var usernameExists = await _db.Users
            .AnyAsync(u => u.Username.ToUpper() == normalizedUsername);

        if (usernameExists)
        {
            ModelState.AddModelError(nameof(model.Username), "Username is already taken");
            return View(model);
        }

        var user = new User
        {
            Username = username,
            DisplayName = model.DisplayName.Trim(),
            AvatarUrl = $"https://i.pravatar.cc/100?u={Uri.EscapeDataString(username)}",
            Bio = "",
            CreatedAt = DateTime.Now,
            IsActive = true
        };

        _db.Users.Add(user);
        await _db.SaveChangesAsync();

        var auth = new Auth
        {
            Id = user.UserId,
            UserName = username,
            NormalizedUserName = normalizedUsername,
            EmailConfirmed = false,
            SecurityStamp = Guid.NewGuid().ToString("N"),
            ConcurrencyStamp = Guid.NewGuid().ToString("N"),
            LockoutEnabled = false,
            AccessFailedCount = 0
        };

        auth.PasswordHash = _passwordHasher.HashPassword(auth, model.Password);

        _db.Auths.Add(auth);
        await _db.SaveChangesAsync();

        await SignInUser(user);

        return Redirect(model.ReturnUrl ?? "/");
    }

    [HttpGet("logout")]
    public async Task<IActionResult> Logout(string? returnUrl = null)
    {
        await HttpContext.SignOutAsync(CookieAuthenticationDefaults.AuthenticationScheme);

        if (!string.IsNullOrWhiteSpace(returnUrl) && Url.IsLocalUrl(returnUrl))
        {
            return Redirect(returnUrl);
        }

        var referer = Request.Headers.Referer.ToString();

        if (!string.IsNullOrWhiteSpace(referer))
        {
            return Redirect(referer);
        }

        return Redirect("/");
    }

    private async Task SignInUser(User user)
    {
        var avatarUrl = string.IsNullOrWhiteSpace(user.AvatarUrl)
            ? "/favicon.ico"
            : user.AvatarUrl;

        var claims = new List<Claim>
        {
            new(ClaimTypes.NameIdentifier, user.UserId.ToString()),
            new(ClaimTypes.Name, user.Username),
            new("display_name", user.DisplayName),
            new("avatar_url", avatarUrl)
        };

        var identity = new ClaimsIdentity(
            claims,
            CookieAuthenticationDefaults.AuthenticationScheme);

        var principal = new ClaimsPrincipal(identity);

        await HttpContext.SignInAsync(
            CookieAuthenticationDefaults.AuthenticationScheme,
            principal);
    }
}