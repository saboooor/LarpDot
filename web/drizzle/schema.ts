import type { AdapterAccountType } from '@auth/qwik/adapters';
import {
  index,
  integer,
  primaryKey,
  sqliteTable,
  text,
} from 'drizzle-orm/sqlite-core';
import type { LarpDotShareEnvelope } from '../src/util/presets';

export const users = sqliteTable('user', {
  id: text('id')
    .primaryKey()
    .$defaultFn(() => crypto.randomUUID()),
  name: text('name'),
  email: text('email').unique(),
  emailVerified: integer('emailVerified', { mode: 'timestamp_ms' }),
  image: text('image'),
});

export const accounts = sqliteTable(
  'account',
  {
    userId: text('userId')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    type: text('type').$type<AdapterAccountType>().notNull(),
    provider: text('provider').notNull(),
    providerAccountId: text('providerAccountId').notNull(),
    refresh_token: text('refresh_token'),
    access_token: text('access_token'),
    expires_at: integer('expires_at'),
    token_type: text('token_type'),
    scope: text('scope'),
    id_token: text('id_token'),
    session_state: text('session_state'),
  },
  (table) => [
    primaryKey({ columns: [table.provider, table.providerAccountId] }),
  ]
);

export const sessions = sqliteTable('session', {
  sessionToken: text('sessionToken').primaryKey(),
  userId: text('userId')
    .notNull()
    .references(() => users.id, { onDelete: 'cascade' }),
  expires: integer('expires', { mode: 'timestamp_ms' }).notNull(),
});

export const presets = sqliteTable(
  'presets',
  {
    id: integer('id').primaryKey({ autoIncrement: true }),
    slug: text('slug').notNull().unique(),
    name: text('name').notNull(),
    author: text('author').notNull(),
    ownerId: text('owner_id').references(() => users.id, {
      onDelete: 'set null',
    }),
    description: text('description').notNull().default(''),
    isBundle: integer('is_bundle', { mode: 'boolean' })
      .notNull()
      .default(false),
    appPackage: text('app_package'),
    appName: text('app_name'),
    islandCount: integer('island_count').notNull().default(1),
    visibility: text('visibility').notNull().default('IDLE'),
    condition: text('condition'),
    payload: text('payload', { mode: 'json' })
      .$type<LarpDotShareEnvelope>()
      .notNull(),
    shareCode: text('share_code').notNull(),
    copies: integer('copies').notNull().default(0),
    createdAt: integer('created_at', { mode: 'timestamp_ms' })
      .notNull()
      .$defaultFn(() => new Date()),
  },
  (table) => [
    index('presets_owner_id_idx').on(table.ownerId),
    index('presets_app_package_idx').on(table.appPackage),
    index('presets_is_bundle_idx').on(table.isBundle),
    index('presets_copies_idx').on(table.copies),
    index('presets_created_at_idx').on(table.createdAt),
  ]
);

export type CatalogPreset = typeof presets.$inferSelect;
export type NewCatalogPreset = typeof presets.$inferInsert;
