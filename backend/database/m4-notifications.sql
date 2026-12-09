-- =============================================================================
-- GivingHands — Milestone 4 / MR-17: notifications table (SQL Server)
-- IDEMPOTENT: safe to run more than once. Same change is also in schema.sql and fix-schema.sql.
-- =============================================================================
USE givinghands_db;
GO

-- -----------------------------------------------------------------------------
-- notifications (MR-17: in-platform notifications)
-- user_id gets the same data type as users.id (INT or BIGINT, it differs between databases),
-- otherwise the foreign key cannot be created.
-- campaign_id has no foreign key on purpose: it is only a link target, and a FK would make
-- deleting a campaign fail once notifications exist (see C-08). Deleting a user removes
-- that user's notifications.
-- -----------------------------------------------------------------------------
IF OBJECT_ID('notifications', 'U') IS NULL
BEGIN
    DECLARE @userIdType NVARCHAR(20) = ISNULL((
        SELECT DATA_TYPE FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_NAME = 'users' AND COLUMN_NAME = 'id'), 'bigint');

    DECLARE @sql NVARCHAR(MAX) = N'
    CREATE TABLE notifications (
        id          BIGINT IDENTITY(1,1) PRIMARY KEY,
        user_id     ' + @userIdType + N'  NOT NULL,
        type        NVARCHAR(60)   NOT NULL,
        title       NVARCHAR(200)  NOT NULL,
        message     NVARCHAR(1000) NOT NULL,
        campaign_id BIGINT         NULL,
        is_read     BIT            NOT NULL CONSTRAINT DF_notifications_is_read DEFAULT 0,
        created_at  DATETIME2      NOT NULL CONSTRAINT DF_notifications_created_at DEFAULT SYSDATETIME(),
        CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );';
    EXEC sp_executesql @sql;
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = 'ix_notifications_user_read_created' AND object_id = OBJECT_ID('notifications')
)
    CREATE INDEX ix_notifications_user_read_created ON notifications (user_id, is_read, created_at DESC);
GO

SELECT TOP 5 * FROM notifications ORDER BY id DESC;
GO
