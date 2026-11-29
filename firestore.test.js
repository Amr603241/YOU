const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: cannot read or write any user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("history").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("favorites").doc("dQw4w9WgXcQ").set({
      title: "Sample Video",
      channelId: "UC123",
      channelName: "Channel",
      thumbnailUrl: "https://example.com/thumb.jpg",
      durationSeconds: 180,
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner: UserPreferences create, partial update, and immutable guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      preferredQuality: "720p",
      sponsorSkipEnabled: true,
      sponsorCategories: ["sponsor", "selfpromo"],
      preferredSourceType: "auto",
      customInstanceUrl: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid partial update preserving createdAt and userId
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredQuality: "1080p",
      sponsorSkipEnabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredQuality: "480p",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject invalid quality enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredQuality: "8K",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner: Subscriptions, History, Favorites, and Playlists CRUD", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Subscription
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("subscriptions").doc("UC_tech_1").set({
      channelName: "Tech Channel",
      channelAvatarUrl: "https://example.com/avatar.png",
      subscriberCountText: "1.2M",
      createdAt: now,
    })
  );

  // History upsert and query
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("history").doc("abcDEF123_-").set({
      title: "Kotlin Media3 Guide",
      channelId: "UC_tech_1",
      channelName: "Tech Channel",
      thumbnailUrl: "https://example.com/t.jpg",
      durationSeconds: 620,
      positionSeconds: 145,
      watchedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("history").orderBy("watchedAt", "desc").get()
  );

  // Favorite with forbidden extra `id` field must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("abcDEF123_-").set({
      id: "abcDEF123_-",
      title: "Kotlin Media3 Guide",
      channelId: "UC_tech_1",
      channelName: "Tech Channel",
      thumbnailUrl: "https://example.com/t.jpg",
      durationSeconds: 620,
      createdAt: now,
    })
  );

  // Valid favorite
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("abcDEF123_-").set({
      title: "Kotlin Media3 Guide",
      channelId: "UC_tech_1",
      channelName: "Tech Channel",
      thumbnailUrl: "https://example.com/t.jpg",
      durationSeconds: 620,
      createdAt: now,
    })
  );

  // Playlist + item
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_watch_later").set({
      name: "Watch Later",
      description: "Saved tutorials",
      itemCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_watch_later")
      .collection("items").doc("abcDEF123_-").set({
        title: "Kotlin Media3 Guide",
        channelId: "UC_tech_1",
        channelName: "Tech Channel",
        thumbnailUrl: "https://example.com/t.jpg",
        durationSeconds: 620,
        addedAt: now,
      })
  );
});

test("Cross-user isolation: Alice cannot read or modify Bob's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const bobDb = context.firestore();
    const now = new Date(Date.now() - 5000);
    await bobDb.collection("users").doc(BOB_UID).collection("favorites").doc("vid_1").set({
      title: "Bob Private Video",
      channelId: "UC_bob",
      channelName: "Bob",
      thumbnailUrl: "",
      durationSeconds: 120,
      createdAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("favorites").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("favorites").doc("vid_1").delete());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("subscriptions").doc("UC_1").set({
      channelName: "Hijack",
      channelAvatarUrl: "",
      subscriberCountText: "0",
      createdAt: new Date(Date.now() - 1000),
    })
  );
});
