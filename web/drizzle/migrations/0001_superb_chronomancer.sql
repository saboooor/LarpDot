CREATE TABLE `catalog_sessions` (
	`token_hash` text PRIMARY KEY NOT NULL,
	`github_id` text NOT NULL,
	`login` text NOT NULL,
	`expires_at` integer NOT NULL
);
--> statement-breakpoint
CREATE INDEX `catalog_sessions_expires_at_idx` ON `catalog_sessions` (`expires_at`);--> statement-breakpoint
ALTER TABLE `presets` ADD `owner_github_id` text;--> statement-breakpoint
CREATE INDEX `presets_owner_github_id_idx` ON `presets` (`owner_github_id`);