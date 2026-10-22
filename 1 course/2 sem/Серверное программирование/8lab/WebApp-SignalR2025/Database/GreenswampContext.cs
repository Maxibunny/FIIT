using Microsoft.EntityFrameworkCore;
using WebApp_SignalR2025.Models;

namespace WebApp_SignalR2025.Database;

public class GreenswampContext : DbContext
{
    public GreenswampContext(DbContextOptions<GreenswampContext> options) : base(options)
    {
    }

    public DbSet<User> Users => Set<User>();
    public DbSet<Auth> Auths => Set<Auth>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.Entity<User>(entity =>
        {
            entity.ToTable("users");
            entity.HasKey(e => e.UserId);

            entity.HasIndex(e => e.Username).IsUnique();

            entity.Property(e => e.UserId).HasColumnName("user_id");
            entity.Property(e => e.Username).HasColumnName("username");
            entity.Property(e => e.DisplayName).HasColumnName("display_name");
            entity.Property(e => e.AvatarUrl).HasColumnName("avatar_url");
            entity.Property(e => e.Bio).HasColumnName("bio");
            entity.Property(e => e.CreatedAt).HasColumnName("created_at").HasColumnType("DATETIME");
            entity.Property(e => e.IsActive).HasColumnName("is_active").HasColumnType("BOOLEAN");

            entity.HasOne(e => e.Auth)
                .WithOne(a => a.User)
                .HasForeignKey<Auth>(a => a.Id)
                .OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<Auth>(entity =>
        {
            entity.ToTable("auth");
            entity.HasKey(e => e.Id);

            entity.Property(e => e.Id)
                .ValueGeneratedNever()
                .HasColumnName("user_id");

            entity.Property(e => e.UserName).HasColumnName("username");
            entity.Property(e => e.NormalizedUserName).HasColumnName("normalized_username");
            entity.Property(e => e.Email).HasColumnName("email");
            entity.Property(e => e.NormalizedEmail).HasColumnName("normalized_email");
            entity.Property(e => e.EmailConfirmed).HasColumnName("email_confirmed");
            entity.Property(e => e.PasswordHash).HasColumnName("password_hash");
            entity.Property(e => e.SecurityStamp).HasColumnName("security_stamp");
            entity.Property(e => e.ConcurrencyStamp).HasColumnName("concurrency_stamp");
            entity.Property(e => e.PhoneNumber).HasColumnName("phone_number");
            entity.Property(e => e.PhoneNumberConfirmed).HasColumnName("phone_number_confirmed");
            entity.Property(e => e.TwoFactorEnabled).HasColumnName("two_factor_enabled");
            entity.Property(e => e.LockoutEnd).HasColumnName("lockout_end");
            entity.Property(e => e.LockoutEnabled).HasColumnName("lockout_enabled");
            entity.Property(e => e.AccessFailedCount).HasColumnName("access_failed_count");

            entity.Property(e => e.LastLogin).HasColumnName("last_login").HasColumnType("DATETIME");
            entity.Property(e => e.ResetToken).HasColumnName("reset_token");
            entity.Property(e => e.TokenExpiry).HasColumnName("token_expiry").HasColumnType("DATETIME");
        });
    }
}