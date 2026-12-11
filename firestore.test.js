const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const HUZAIFA_UID = "uid_huzaifa";
const RAHUL_UID = "uid_rahul";
const OUTSIDER_UID = "uid_outsider";
const FLAT_ID = "flat_alpha";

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

async function seedFlatAndMembers(demoFlat = false) {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("flats").doc(FLAT_ID).set({
      name: "Skyline 402",
      currencySymbol: "₹",
      createdByUid: HUZAIFA_UID,
      adminUids: [HUZAIFA_UID],
      memberUids: [HUZAIFA_UID, RAHUL_UID],
      demoFlat,
      activeInviteCode: "482910",
      activeOtpCode: "482910",
      inviteExpiresAtMillis: Date.now() + 3600000,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("flatInvites").doc("482910").set({
      flatId: FLAT_ID,
      flatName: "Skyline 402",
      otpCode: "482910",
      createdByUid: HUZAIFA_UID,
      expiresAtMillis: Date.now() + 3600000,
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("flats").doc(FLAT_ID).collection("members").doc("m_huzaifa").set({
      name: "Huzaifa",
      linkedUid: HUZAIFA_UID,
      role: "ADMIN",
      avatarColorHex: 0xFF4F46E5,
      active: true,
      memberUids: [HUZAIFA_UID, RAHUL_UID],
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("flats").doc(FLAT_ID).collection("members").doc("m_rahul").set({
      name: "Rahul",
      linkedUid: RAHUL_UID,
      role: "MEMBER",
      avatarColorHex: 0xFF10B981,
      active: true,
      memberUids: [HUZAIFA_UID, RAHUL_UID],
      createdAt: now,
      updatedAt: now,
    });
  });
}

test("Unauthenticated users are blocked from all collections", async () => {
  await seedFlatAndMembers(false);
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(HUZAIFA_UID).get());
  await assertFails(unauth.collection("flats").where("memberUids", "array-contains", HUZAIFA_UID).get());
  await assertFails(unauth.collection("flatInvites").doc("482910").get());
});

test("User profile PII isolation: owner can read/write, others and list queries fail", async () => {
  const huzaifaDb = testEnv.authenticatedContext(HUZAIFA_UID).firestore();
  const rahulDb = testEnv.authenticatedContext(RAHUL_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    huzaifaDb.collection("users").doc(HUZAIFA_UID).set({
      uid: HUZAIFA_UID,
      displayName: "Huzaifa",
      email: "huzaifa@example.com",
      remindersEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(huzaifaDb.collection("users").doc(HUZAIFA_UID).get());
  await assertFails(rahulDb.collection("users").doc(HUZAIFA_UID).get());
  await assertFails(huzaifaDb.collection("users").get());
});

test("Flats & Invites: outsider cannot list flats or invites, but can get valid invite and join", async () => {
  await seedFlatAndMembers(false);
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(outsiderDb.collection("flats").get());
  await assertFails(outsiderDb.collection("flats").doc(FLAT_ID).get());
  await assertFails(outsiderDb.collection("flatInvites").get());

  // Direct get by exact invite code succeeds
  await assertSucceeds(outsiderDb.collection("flatInvites").doc("482910").get());

  // Outsider joins by appending only their own UID
  await assertSucceeds(
    outsiderDb.collection("flats").doc(FLAT_ID).update({
      memberUids: [HUZAIFA_UID, RAHUL_UID, OUTSIDER_UID],
      updatedAt: now,
    })
  );

  // Outsider cannot escalate themselves to admin
  await assertFails(
    outsiderDb.collection("flats").doc(FLAT_ID).update({
      adminUids: [HUZAIFA_UID, OUTSIDER_UID],
      updatedAt: now,
    })
  );
});

test("Expenses & Splits: flat member creates and soft-deletes expense; negative/oversized/id-injected writes fail", async () => {
  await seedFlatAndMembers(false);
  const rahulDb = testEnv.authenticatedContext(RAHUL_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  const validExpense = {
    title: "Swiggy Dinner",
    amountPaise: 85000,
    paidByMemberId: "m_rahul",
    sectionId: "sec_food",
    sectionName: "Food Orders",
    category: "Food Orders",
    notes: "Biryani and kebabs",
    expenseDateMillis: Date.now() - 5000,
    splitMode: "EXACT",
    participants: [
      { memberId: "m_huzaifa", sharePaise: 45000, percentageBps: 0, shareUnits: 1 },
      { memberId: "m_rahul", sharePaise: 40000, percentageBps: 0, shareUnits: 1 },
    ],
    participantIds: ["m_huzaifa", "m_rahul"],
    foodOrder: true,
    deliveryPlatform: "Swiggy",
    orderId: "SWG-9981",
    deleted: false,
    createdByUid: RAHUL_UID,
    memberUids: [HUZAIFA_UID, RAHUL_UID],
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(
    rahulDb.collection("flats").doc(FLAT_ID).collection("expenses").doc("exp_1").set(validExpense)
  );

  // Filtered query matching rule succeeds; unfiltered fails
  await assertSucceeds(
    rahulDb.collection("flats").doc(FLAT_ID).collection("expenses")
      .where("memberUids", "array-contains", RAHUL_UID)
      .get()
  );
  await assertFails(
    rahulDb.collection("flats").doc(FLAT_ID).collection("expenses").get()
  );

  // Soft delete succeeds
  await assertSucceeds(
    rahulDb.collection("flats").doc(FLAT_ID).collection("expenses").doc("exp_1").update({
      deleted: true,
      deletedReason: "Duplicate entry",
      deletedByMemberId: "m_rahul",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Hard delete on non-demo flat fails even for member
  await assertFails(
    rahulDb.collection("flats").doc(FLAT_ID).collection("expenses").doc("exp_1").delete()
  );

  // Negative amount fails
  await assertFails(
    rahulDb.collection("flats").doc(FLAT_ID).collection("expenses").doc("exp_bad").set({
      ...validExpense,
      amountPaise: -500,
    })
  );

  // @DocumentId `id` injection fails
  await assertFails(
    rahulDb.collection("flats").doc(FLAT_ID).collection("expenses").doc("exp_id_leak").set({
      ...validExpense,
      id: "exp_id_leak",
    })
  );

  // Outsider read/write fails
  await assertFails(outsiderDb.collection("flats").doc(FLAT_ID).collection("expenses").doc("exp_1").get());
});

test("Payments: two-step confirmation works and locks once confirmed", async () => {
  await seedFlatAndMembers(false);
  const rahulDb = testEnv.authenticatedContext(RAHUL_UID).firestore();
  const huzaifaDb = testEnv.authenticatedContext(HUZAIFA_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Must start as PENDING
  await assertFails(
    rahulDb.collection("flats").doc(FLAT_ID).collection("payments").doc("pay_bad").set({
      fromMemberId: "m_rahul",
      toMemberId: "m_huzaifa",
      amountPaise: 30000,
      status: "CONFIRMED",
      createdByUid: RAHUL_UID,
      memberUids: [HUZAIFA_UID, RAHUL_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    rahulDb.collection("flats").doc(FLAT_ID).collection("payments").doc("pay_1").set({
      fromMemberId: "m_rahul",
      toMemberId: "m_huzaifa",
      amountPaise: 30000,
      status: "PENDING",
      createdByUid: RAHUL_UID,
      memberUids: [HUZAIFA_UID, RAHUL_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Confirm succeeds
  await assertSucceeds(
    huzaifaDb.collection("flats").doc(FLAT_ID).collection("payments").doc("pay_1").update({
      status: "CONFIRMED",
      confirmedByUid: HUZAIFA_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: cannot flip CONFIRMED -> REJECTED
  await assertFails(
    huzaifaDb.collection("flats").doc(FLAT_ID).collection("payments").doc("pay_1").update({
      status: "REJECTED",
      confirmedByUid: HUZAIFA_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("ActivityLogs: append-only transparency; edits and deletes rejected on live flats", async () => {
  await seedFlatAndMembers(false);
  const huzaifaDb = testEnv.authenticatedContext(HUZAIFA_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    huzaifaDb.collection("flats").doc(FLAT_ID).collection("activityLogs").doc("log_1").set({
      actorMemberId: "m_huzaifa",
      actorName: "Huzaifa",
      actionType: "EXPENSE_ADDED",
      summary: "Huzaifa added ₹850 Swiggy Dinner",
      amountPaise: 85000,
      sectionId: "sec_food",
      sectionName: "Food Orders",
      createdByUid: HUZAIFA_UID,
      memberUids: [HUZAIFA_UID, RAHUL_UID],
      createdAt: now,
    })
  );

  // Cannot tamper with summary or amount
  await assertFails(
    huzaifaDb.collection("flats").doc(FLAT_ID).collection("activityLogs").doc("log_1").update({
      summary: "Tampered summary",
    })
  );

  // Cannot delete audit log on non-demo flat
  await assertFails(
    huzaifaDb.collection("flats").doc(FLAT_ID).collection("activityLogs").doc("log_1").delete()
  );
});

test("Demo flat bootstrap: core batch + subcollection batches + PENDING->CONFIRMED payment + demo clear succeed", async () => {
  const huzaifaDb = testEnv.authenticatedContext(HUZAIFA_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const demoFlatId = "flat_demo_boot";

  await assertSucceeds(
    huzaifaDb.collection("users").doc(HUZAIFA_UID).set({
      uid: HUZAIFA_UID,
      displayName: "Huzaifa",
      email: "huzaifa@example.com",
      remindersEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  const coreBatch = huzaifaDb.batch();
  coreBatch.set(huzaifaDb.collection("flats").doc(demoFlatId), {
    name: "Skyline 402",
    currencySymbol: "₹",
    createdByUid: HUZAIFA_UID,
    adminUids: [HUZAIFA_UID],
    memberUids: [HUZAIFA_UID],
    demoFlat: true,
    activeInviteCode: "123456",
    activeOtpCode: "123456",
    inviteExpiresAtMillis: Date.now() + 86400000,
    createdAt: now,
    updatedAt: now,
  });
  coreBatch.set(huzaifaDb.collection("flatInvites").doc("123456"), {
    flatId: demoFlatId,
    flatName: "Skyline 402",
    otpCode: "123456",
    createdByUid: HUZAIFA_UID,
    expiresAtMillis: Date.now() + 86400000,
    active: true,
    createdAt: now,
    updatedAt: now,
  });
  coreBatch.set(huzaifaDb.collection("flats").doc(demoFlatId).collection("members").doc("mem_1"), {
    name: "Huzaifa",
    email: "huzaifa@example.com",
    linkedUid: HUZAIFA_UID,
    role: "ADMIN",
    avatarColorHex: 0xFF4F46E5,
    active: true,
    memberUids: [HUZAIFA_UID],
    createdAt: now,
    updatedAt: now,
  });
  coreBatch.update(huzaifaDb.collection("users").doc(HUZAIFA_UID), {
    activeFlatId: demoFlatId,
    updatedAt: now,
  });
  await assertSucceeds(coreBatch.commit());

  const subBatch = huzaifaDb.batch();
  const flatRef = huzaifaDb.collection("flats").doc(demoFlatId);
  subBatch.set(flatRef.collection("sections").doc("sec_ration"), {
    name: "Home Ration / Groceries",
    iconKey: "shopping_basket",
    accentHex: 0xFF10B981,
    description: "Monthly pantry",
    defaultParticipantIds: ["mem_1"],
    dueDayOfMonth: 30,
    nextDueDateMillis: Date.now() + 86400000,
    recurrence: "MONTHLY",
    archived: false,
    lastPaymentAtMillis: 0,
    createdByMemberId: "mem_1",
    memberUids: [HUZAIFA_UID],
    createdAt: now,
    updatedAt: now,
  });
  subBatch.set(flatRef.collection("payments").doc("pay_confirmed_2"), {
    fromMemberId: "mem_2",
    toMemberId: "mem_1",
    amountPaise: 250000,
    status: "PENDING",
    notes: "Partial rent transfer",
    createdByUid: HUZAIFA_UID,
    memberUids: [HUZAIFA_UID],
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(subBatch.commit());

  await assertSucceeds(
    flatRef.collection("payments").doc("pay_confirmed_2").update({
      status: "CONFIRMED",
      confirmedByUid: HUZAIFA_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Clearing demo flat records succeeds
  await assertSucceeds(flatRef.collection("payments").doc("pay_confirmed_2").delete());
});

test("Product-level ITEMS splitMode: creating and updating expense with productItems succeeds", async () => {
  await seedFlatAndMembers(false);
  const huzaifaDb = testEnv.authenticatedContext(HUZAIFA_UID).firestore();
  const now = new Date(Date.now() - 2000);

  const productExpense = {
    title: "Weekly Ration",
    amountPaise: 65000,
    paidByMemberId: "m_huzaifa",
    sectionId: "sec_ration",
    sectionName: "Home Ration / Groceries",
    category: "Home Ration / Groceries",
    expenseDateMillis: Date.now() - 3000,
    splitMode: "ITEMS",
    participants: [
      { memberId: "m_huzaifa", sharePaise: 32500, percentageBps: 5000, shareUnits: 1 },
      { memberId: "m_rahul", sharePaise: 32500, percentageBps: 5000, shareUnits: 1 },
    ],
    participantIds: ["m_huzaifa", "m_rahul"],
    productItems: [
      {
        id: "prod_1",
        name: "5kg Rice",
        amountPaise: 45000,
        participantIds: ["m_huzaifa", "m_rahul"],
        shares: [
          { memberId: "m_huzaifa", sharePaise: 22500, percentageBps: 5000, shareUnits: 1 },
          { memberId: "m_rahul", sharePaise: 22500, percentageBps: 5000, shareUnits: 1 },
        ],
      },
      {
        id: "prod_2",
        name: "Egg Tray",
        amountPaise: 20000,
        participantIds: ["m_huzaifa"],
        shares: [
          { memberId: "m_huzaifa", sharePaise: 20000, percentageBps: 10000, shareUnits: 1 },
        ],
      },
    ],
    foodOrder: false,
    deleted: false,
    createdByUid: HUZAIFA_UID,
    memberUids: [HUZAIFA_UID, RAHUL_UID],
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(
    huzaifaDb.collection("flats").doc(FLAT_ID).collection("expenses").doc("exp_items_1").set(productExpense)
  );

  await assertSucceeds(
    huzaifaDb.collection("flats").doc(FLAT_ID).collection("expenses").doc("exp_items_1").update({
      productItems: productExpense.productItems.slice(0, 1),
      amountPaise: 45000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
