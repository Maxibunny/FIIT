using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using System.Diagnostics;
using System.Security.Claims;
using WebApp_SignalR2025.Database;
using WebApp_SignalR2025.Models;
using WebApp_SignalR2025.ViewModels;

namespace WebApp_SignalR2025.Controllers
{
    public class HomeController : Controller
    {
        private readonly ILogger<HomeController> _logger;
        private readonly GreenswampContext _db;

        public HomeController(ILogger<HomeController> logger, GreenswampContext db)
        {
            _logger = logger;
            _db = db;
        }

        [Authorize]
        public async Task<IActionResult> Index()
        {
            var rawUserId = User.FindFirstValue(ClaimTypes.NameIdentifier);

            if (!int.TryParse(rawUserId, out var userId))
            {
                return Redirect("/account/login");
            }

            var user = await _db.Users
                .AsNoTracking()
                .FirstOrDefaultAsync(u => u.UserId == userId && u.IsActive);

            if (user == null)
            {
                await HttpContext.SignOutAsync();
                return Redirect("/account/login");
            }

            var model = new ChatPageViewModel
            {
                UserId = user.UserId,
                Username = user.Username,
                DisplayName = user.DisplayName,
                AvatarUrl = string.IsNullOrWhiteSpace(user.AvatarUrl)
                    ? "/favicon.ico"
                    : user.AvatarUrl
            };

            return View(model);
        }

        public IActionResult Privacy()
        {
            return View();
        }

        [ResponseCache(Duration = 0, Location = ResponseCacheLocation.None, NoStore = true)]
        public IActionResult Error()
        {
            return View(new ErrorViewModel { RequestId = Activity.Current?.Id ?? HttpContext.TraceIdentifier });
        }
    }
}