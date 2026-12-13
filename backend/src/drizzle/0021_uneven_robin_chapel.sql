CREATE TABLE "DemoState" (
	"id" text PRIMARY KEY NOT NULL,
	"lastResetAt" timestamp(3) NOT NULL,
	"nextResetAt" timestamp(3) NOT NULL,
	"seedVersion" integer NOT NULL,
	"resetCount" integer DEFAULT 0 NOT NULL,
	"updatedAt" timestamp(3) NOT NULL
);
