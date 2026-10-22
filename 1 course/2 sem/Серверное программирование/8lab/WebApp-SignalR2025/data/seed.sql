PRAGMA foreign_keys = ON;

INSERT INTO users (username, display_name, avatar_url, bio)
VALUES
('frog_admin', 'Frog Admin', 'https://i.pravatar.cc/100?u=frog_admin', 'Default demo user'),
('pond_guest', 'Pond Guest', 'https://i.pravatar.cc/100?u=pond_guest', 'Second demo user');

// Этот seed создаёт только пользователей без паролей. Для входа лучше регистрировать пользователей через /account/register.