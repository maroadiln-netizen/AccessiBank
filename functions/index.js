const {onDocumentCreated, onDocumentUpdated} = require('firebase-functions/v2/firestore');
const {onRequest} = require('firebase-functions/v2/https');
const {onSchedule} = require('firebase-functions/v2/scheduler');
const admin = require('firebase-admin');

admin.initializeApp();

/**
 * Cloud Function: Send FCM notification when a new transaction is created
 * Triggers automatically when a document is added to the 'transactions' collection
 */
exports.sendTransactionNotification = onDocumentCreated({
  document: 'transactions/{transactionId}',
  region: 'us-central1'
}, async (event) => {
  console.log('=== CLOUD FUNCTION TRIGGERED ===');
  console.log('Event params:', event.params);
  console.log('Event data exists:', !!event.data);
  
  try {
    const snap = event.data;
    if (!snap) {
      console.log('No data in snapshot');
      return;
    }
    
    const transaction = snap.data();
    const transactionId = event.params.transactionId;

    console.log('=== TRANSACTION DETAILS ===');
    console.log('Transaction ID:', transactionId);
    console.log('Transaction type:', transaction.type);
    console.log('Amount (cents):', transaction.amountCents);
    console.log('Recipient User ID:', transaction.recipientUserId);
    console.log('Sender User ID:', transaction.senderUserId);
    console.log('Account Owner ID:', transaction.accountOwnerId);

    // Send notifications for both CREDIT (money received) and DEBIT (money sent)
    // This ensures notifications work even when the app is closed
    console.log('Processing notification for transaction type:', transaction.type);
    
    // Check if notification should be skipped (e.g., for reversal initiator)
    if (transaction.skipNotification) {
      console.log('Skipping notification as requested by transaction');
      return null;
    }

    // Determine who should receive the notification based on the account being affected
    // Get the account owner to determine the correct user to notify
    let notificationUserId = null;
    
    if (transaction.type === 'CREDIT') {
      // For CREDIT: recipient receives notification (they got money)
      notificationUserId = transaction.recipientUserId;
    } else if (transaction.type === 'DEBIT') {
      // For DEBIT: Find the user who owns the account being debited
      const accountDoc = await admin.firestore()
        .collection('accounts')
        .doc(transaction.accountOwnerId)
        .get();
      
      if (accountDoc.exists) {
        const accountData = accountDoc.data();
        notificationUserId = accountData.userId;
        console.log(`DEBIT notification will go to account owner: ${notificationUserId}`);
      } else {
        // Account not found - this is an error condition, don't send notification to wrong person
        console.log('Account not found for DEBIT transaction, skipping notification (account may have been deleted)');
        return null;
      }
    }
    
    if (!notificationUserId) {
      console.log('No notification user ID found');
      return null;
    }

    console.log(`Sending ${transaction.type} notification to user:`, notificationUserId);

    // Get user's FCM token from users collection
    const userDoc = await admin.firestore()
      .collection('users')
      .doc(notificationUserId)
      .get();

    if (!userDoc.exists) {
      console.log('Notification user not found');
      return null;
    }

    const userData = userDoc.data();
    const fcmToken = userData.fcmToken;

    if (!fcmToken) {
      console.log('User has no FCM token registered');
      return null;
    }

    // Check if push notifications are enabled for this user
    const pushNotificationsEnabled = userData.pushNotificationsEnabled !== false; // Default to true if not set
    if (!pushNotificationsEnabled) {
      console.log('Push notifications are disabled for this user');
      return null;
    }

    console.log('FCM token found and push notifications enabled, preparing notification');

    // Get user's account to show new balance
    const accountQuery = await admin.firestore()
      .collection('accounts')
      .where('userId', '==', notificationUserId)
      .limit(1)
      .get();

    let newBalance = null;
    if (!accountQuery.empty) {
      const accountData = accountQuery.docs[0].data();
      newBalance = accountData.balanceCents;
      console.log('User new balance:', newBalance);
    }

    // Parse sender/recipient info from description
    const description = transaction.description || '';
    let senderName = 'someone';
    let recipientName = 'someone';
    
    if (transaction.type === 'CREDIT') {
      // Money received - parse sender from description
      if (description.includes('from ')) {
        senderName = description.split('from ')[1].split(' -')[0].split(':')[0].trim();
      }
    } else if (transaction.type === 'DEBIT') {
      // Money sent - parse recipient from description
      if (description.includes('to ')) {
        recipientName = description.split('to ')[1].split(' -')[0].split(':')[0].trim();
      }
    }

    // Format amount
    const amountRands = (transaction.amountCents / 100).toFixed(2);

    // Build notification message based on transaction type
    let messageBody = '';
    let notificationTitle = '';
    
    // Check if this is a reversal transaction
    const isReversal = description.includes('Reversal');
    
    if (transaction.type === 'CREDIT') {
      if (isReversal) {
        notificationTitle = '🔄 Reversal - Money Received';
        messageBody = `Debit order reversed: You received R${amountRands} back from ${senderName}`;
      } else {
        notificationTitle = '💰 Money Received';
        messageBody = `You received R${amountRands} from ${senderName}`;
      }
    } else if (transaction.type === 'DEBIT') {
      if (isReversal) {
        notificationTitle = '🔄 Debit Order Reversed';
        messageBody = `Debit order reversed: You returned R${amountRands} to ${senderName}`;
      } else {
        notificationTitle = '💸 Money Sent';
        messageBody = `You sent R${amountRands} to ${recipientName}`;
      }
    } else {
      notificationTitle = '💳 Transaction';
      messageBody = `Transaction of R${amountRands}`;
    }

    // Add new balance if available
    if (newBalance !== null) {
      const balanceRands = Math.floor(newBalance / 100);
      const balanceCents = (newBalance % 100).toString().padStart(2, '0');
      messageBody += `\nNew Balance: R${balanceRands}.${balanceCents}`;
    }

    // Generate unique tag for this notification to prevent grouping
    const notificationTag = `transaction_${transactionId}_${Date.now()}`;
    
    // Create FCM message with BOTH notification and data payloads
    const message = {
      token: fcmToken,
      notification: {
        title: notificationTitle,
        body: messageBody,
      },
      data: {
        type: 'transaction',
        transaction_type: transaction.type.toLowerCase(),
        amount: amountRands,
        sender: transaction.type === 'CREDIT' ? senderName : '',
        recipient: transaction.type === 'DEBIT' ? recipientName : '',
        transaction_id: transactionId,
        notification_tag: notificationTag,
        timestamp: Date.now().toString(),
        force_heads_up: 'true',
        priority: 'high',
        click_action: 'FLUTTER_NOTIFICATION_CLICK',
        is_debit_order: transaction.debitOrderId ? 'true' : 'false'
      },
      android: {
        priority: 'high',
        notification: {
          channelId: 'transaction_notifications',
          tag: notificationTag,
          sound: 'default',
          icon: 'ic_bank_building',
          color: '#2196F3',
        }
      },
      apns: {
        headers: {
          'apns-priority': '10',
          'apns-push-type': 'alert',
        },
        payload: {
          aps: {
            alert: {
              title: '💰 Money Received',
              body: messageBody,
            },
            badge: 1,
            sound: 'default',
            'content-available': 1,
            'mutable-content': 1,
          }
        }
      },
      webpush: {
        notification: {
          title: '💰 Money Received',
          body: messageBody,
          icon: '/icon-192x192.png',
          badge: '/badge-72x72.png',
          requireInteraction: true,
          silent: false,
        }
      }
    };

    console.log('Sending notification to user:', notificationUserId);
    console.log('Notification payload:', JSON.stringify(message.data, null, 2));

    // Send the notification
    const response = await admin.messaging().send(message);
    console.log('Notification sent successfully:', response);

    return response;

  } catch (error) {
    console.error('Error sending notification:', error);
    return null;
  }
});

/**
 * Cloud Function: Clean up old FCM tokens (optional maintenance function)
 * Can be triggered manually via HTTP request
 */
exports.cleanupInvalidTokens = onRequest(async (req, res) => {
  try {
    const usersRef = admin.firestore().collection('users');
    const snapshot = await usersRef.get();
    
    let cleaned = 0;
    const batch = admin.firestore().batch();
    
    snapshot.forEach(doc => {
      const data = doc.data();
      // Clean up tokens older than 90 days (optional logic)
      if (data.fcmToken && data.fcmTokenUpdated) {
        const tokenAge = Date.now() - data.fcmTokenUpdated;
        if (tokenAge > 90 * 24 * 60 * 60 * 1000) {
          batch.update(doc.ref, { fcmToken: admin.firestore.FieldValue.delete() });
          cleaned++;
        }
      }
    });
    
    await batch.commit();
    res.json({ success: true, tokensCleared: cleaned });
  } catch (error) {
    console.error('Error cleaning tokens:', error);
    res.status(500).json({ error: error.message });
  }
});

/**
 * Test function to verify Cloud Functions are working
 */
exports.testFunction = onRequest(async (req, res) => {
  console.log('Test function called');
  res.json({ message: 'Cloud Functions are working!', timestamp: new Date().toISOString() });
});

/**
 * Check which users have FCM tokens
 */
exports.checkFCMTokens = onRequest(async (req, res) => {
  try {
    console.log('Checking FCM tokens for all users');
    
    const usersSnapshot = await admin.firestore().collection('users').get();
    
    const usersInfo = [];
    usersSnapshot.forEach(doc => {
      const data = doc.data();
      usersInfo.push({
        userId: doc.id,
        name: data.name || 'Unknown',
        username: data.username || 'Unknown',
        email: data.email || 'Unknown',
        hasFcmToken: !!data.fcmToken,
        fcmTokenLength: data.fcmToken ? data.fcmToken.length : 0,
        fcmTokenUpdated: data.fcmTokenUpdated ? new Date(data.fcmTokenUpdated).toISOString() : 'Never'
      });
    });
    
    console.log('Users FCM token info:', usersInfo);
    
    res.json({ 
      success: true, 
      totalUsers: usersInfo.length,
      usersWithTokens: usersInfo.filter(u => u.hasFcmToken).length,
      users: usersInfo
    });
    
  } catch (error) {
    console.error('Error checking FCM tokens:', error);
    res.status(500).json({ error: error.message });
  }
});

/**
 * Manual test function to create a transaction and test the trigger
 */
exports.testTransactionTrigger = onRequest(async (req, res) => {
  try {
    console.log('Testing transaction trigger');
    
    // Create a test transaction document
    const testTransaction = {
      accountOwnerId: 'test-account-id',
      type: 'CREDIT',
      amountCents: 1000,
      description: 'Test transaction from Cloud Function',
      recipientUserId: 'test-user-id',
      senderUserId: 'test-sender-id',
      dateUtcMillis: new Date(),
      createdAt: new Date()
    };
    
    const docRef = await admin.firestore().collection('transactions').add(testTransaction);
    console.log('Test transaction created with ID:', docRef.id);
    
    res.json({ 
      success: true, 
      message: 'Test transaction created',
      transactionId: docRef.id
    });
    
  } catch (error) {
    console.error('Error creating test transaction:', error);
    res.status(500).json({ error: error.message });
  }
});

/**
 * Manual test function to send a notification
 */
exports.testNotification = onRequest(async (req, res) => {
  try {
    console.log('Manual notification test called');
    
    // Get all users from Firestore to see what's available
    const usersSnapshot = await admin.firestore().collection('users').get();
    
    console.log(`Found ${usersSnapshot.size} users in database`);
    
    if (usersSnapshot.empty) {
      res.status(404).json({ error: 'No users found in database' });
      return;
    }
    
    // Log details about all users
    const usersInfo = [];
    usersSnapshot.forEach(doc => {
      const data = doc.data();
      usersInfo.push({
        userId: doc.id,
        name: data.name || 'Unknown',
        email: data.email || 'Unknown',
        hasFcmToken: !!data.fcmToken,
        fcmTokenUpdated: data.fcmTokenUpdated || 'Never'
      });
    });
    
    console.log('Users info:', usersInfo);
    
    // Find a user with FCM token
    let userDoc = null;
    let userData = null;
    
    for (const doc of usersSnapshot.docs) {
      const data = doc.data();
      if (data.fcmToken) {
        userDoc = doc;
        userData = data;
        break;
      }
    }
    
    if (!userDoc) {
      res.status(404).json({ 
        error: 'No FCM token found for any user',
        usersInfo: usersInfo
      });
      return;
    }
    
    const fcmToken = userData.fcmToken;
    
    // Send test notification with both notification and data payloads
    const message = {
      token: fcmToken,
      notification: {
        title: '🧪 Test Notification',
        body: 'Cloud Function is working!',
      },
      data: {
        type: 'test',
        timestamp: Date.now().toString(),
      }
    };
    
    const response = await admin.messaging().send(message);
    console.log('Test notification sent:', response);
    
    res.json({ 
      success: true, 
      message: 'Test notification sent!',
      response: response 
    });
    
  } catch (error) {
    console.error('Error in test notification:', error);
    res.status(500).json({ error: error.message });
  }
});

/**
 * Cloud Function: Process debit orders that are due
 * Runs every minute to check for debit orders that need to be processed
 * Supports test frequencies (10s, 20s, 30s) for development/testing
 * Note: Due to Cloud Scheduler limitations, this runs every 1 minute.
 * For test frequencies, multiple payments may be processed in a single run.
 */
exports.processDebitOrders = onSchedule({
  schedule: 'every 1 minutes',
  region: 'us-central1',
  timeoutSeconds: 540,
  memory: '256MiB'
}, async (event) => {
  console.log('=== PROCESSING DEBIT ORDERS ===');
  const now = new Date();
  
  try {
    // Get all ACTIVE debit orders
    const debitOrdersSnapshot = await admin.firestore()
      .collection('debitOrders')
      .where('status', '==', 'ACTIVE')
      .get();
    
    console.log(`Found ${debitOrdersSnapshot.size} active debit orders`);
    
    const processPromises = [];
    
    for (const doc of debitOrdersSnapshot.docs) {
      const debitOrder = doc.data();
      const debitOrderId = doc.id;
      
      // Check if this debit order is due
      const nextPaymentDate = debitOrder.nextPaymentDate?.toDate();
      
      if (!nextPaymentDate) {
        console.log(`Debit order ${debitOrderId} has no next payment date, skipping`);
        continue;
      }
      
      console.log(`Debit order ${debitOrderId}: Next payment ${nextPaymentDate.toISOString()}, Now: ${now.toISOString()}`);
      
      // Check if payment is due (allow 5 second buffer for timing issues)
      if (now.getTime() >= (nextPaymentDate.getTime() - 5000)) {
        console.log(`Processing debit order ${debitOrderId} for ${debitOrder.companyName}`);
        processPromises.push(executeDebitOrder(debitOrderId, debitOrder));
      } else {
        console.log(`Debit order ${debitOrderId} not due yet (${Math.round((nextPaymentDate.getTime() - now.getTime()) / 1000)}s remaining)`);
      }
    }
    
    await Promise.all(processPromises);
    console.log(`Processed ${processPromises.length} debit orders`);
    
  } catch (error) {
    console.error('Error processing debit orders:', error);
  }
});

/**
 * Helper function to calculate monthly EAP spending for an account
 */
async function calculateMonthlyEapSpending(accountId) {
  try {
    const now = new Date();
    const startOfMonth = new Date(now.getFullYear(), now.getMonth(), 1);
    
    // Get all transactions for this account from current month
    const transactionsSnapshot = await admin.firestore()
      .collection('transactions')
      .where('accountOwnerId', '==', accountId)
      .get();
    
    let totalSpending = 0;
    
    transactionsSnapshot.forEach(doc => {
      const transaction = doc.data();
      const transactionDate = transaction.dateUtcMillis?.toDate();
      
      // Only count DEBIT transactions from current month that aren't internal transfers
      if (transaction.type === 'DEBIT' && 
          transactionDate && 
          transactionDate >= startOfMonth &&
          transaction.senderUserId !== transaction.recipientUserId) {
        totalSpending += transaction.amountCents;
      }
    });
    
    console.log(`Monthly EAP spending for account ${accountId}: R${totalSpending / 100}`);
    return totalSpending;
  } catch (error) {
    console.error(`Error calculating EAP spending: ${error}`);
    return 0;
  }
}

/**
 * Helper function to execute a single debit order
 */
async function executeDebitOrder(debitOrderId, debitOrder) {
  try {
    console.log(`Executing debit order ${debitOrderId}`);
    
    // Get the SENDER's account (person who created the debit order)
    const senderAccountsSnapshot = await admin.firestore()
      .collection('accounts')
      .where('userId', '==', debitOrder.userId)
      .limit(1)
      .get();
    
    if (senderAccountsSnapshot.empty) {
      console.log(`No sender account found for user ${debitOrder.userId}`);
      await admin.firestore()
        .collection('debitOrders')
        .doc(debitOrderId)
        .update({
          status: 'FAILED',
          lastFailureReason: 'Sender account not found',
          lastFailureDate: admin.firestore.FieldValue.serverTimestamp()
        });
      return;
    }
    
    const senderAccountDoc = senderAccountsSnapshot.docs[0];
    const senderAccount = senderAccountDoc.data();
    const senderAccountId = senderAccountDoc.id;
    
    // Get the RECIPIENT's account (using the account number stored in accountId field)
    const recipientAccountsSnapshot = await admin.firestore()
      .collection('accounts')
      .where('accountNumber', '==', debitOrder.accountId)
      .limit(1)
      .get();
    
    if (recipientAccountsSnapshot.empty) {
      console.log(`No recipient account found with number ${debitOrder.accountId}`);
      await admin.firestore()
        .collection('debitOrders')
        .doc(debitOrderId)
        .update({
          status: 'FAILED',
          lastFailureReason: 'Recipient account not found - invalid account number',
          lastFailureDate: admin.firestore.FieldValue.serverTimestamp()
        });
      return;
    }
    
    const recipientAccountDoc = recipientAccountsSnapshot.docs[0];
    const recipientAccount = recipientAccountDoc.data();
    const recipientAccountId = recipientAccountDoc.id;
    
    // Check EAP limit BEFORE processing payment
    const eapLimitCents = senderAccount.eapLimitCents || 50000000; // Default R500,000 if not set
    const monthlySpending = await calculateMonthlyEapSpending(senderAccountId);
    const remainingEapLimit = eapLimitCents - monthlySpending;
    
    if (debitOrder.amountCents > remainingEapLimit) {
      console.log(`Debit order ${debitOrderId} would exceed EAP limit. Required: ${debitOrder.amountCents}, Remaining: ${remainingEapLimit}`);
      await admin.firestore()
        .collection('debitOrders')
        .doc(debitOrderId)
        .update({
          status: 'FAILED',
          lastFailureReason: `EAP limit exceeded. Remaining limit: R${remainingEapLimit / 100}`,
          lastFailureDate: admin.firestore.FieldValue.serverTimestamp()
        });
      return;
    }
    
    // Check if sender has sufficient balance
    if (senderAccount.balanceCents < debitOrder.amountCents) {
      console.log(`Insufficient balance for debit order ${debitOrderId}`);
      await admin.firestore()
        .collection('debitOrders')
        .doc(debitOrderId)
        .update({
          status: 'FAILED',
          lastFailureReason: 'Insufficient balance',
          lastFailureDate: admin.firestore.FieldValue.serverTimestamp()
        });
      return;
    }
    
    // ATOMIC TRANSACTION: Update both balances atomically to prevent race conditions
    const db = admin.firestore();
    await db.runTransaction(async (transaction) => {
      const senderRef = db.collection('accounts').doc(senderAccountId);
      const recipientRef = db.collection('accounts').doc(recipientAccountId);
      
      const senderDoc = await transaction.get(senderRef);
      const recipientDoc = await transaction.get(recipientRef);
      
      const currentSenderBalance = senderDoc.data().balanceCents;
      const currentRecipientBalance = recipientDoc.data().balanceCents;
      
      // Verify sender still has sufficient balance (double-check for race condition)
      if (currentSenderBalance < debitOrder.amountCents) {
        throw new Error('Insufficient balance during transaction');
      }
      
      // Update both balances atomically
      transaction.update(senderRef, {balanceCents: currentSenderBalance - debitOrder.amountCents});
      transaction.update(recipientRef, {balanceCents: currentRecipientBalance + debitOrder.amountCents});
    });
    
    // Create DEBIT transaction for sender
    const debitTransaction = {
      accountId: senderAccountId,
      accountOwnerId: senderAccountId,  // Fixed: should be accountId, not userId
      senderUserId: debitOrder.userId,
      recipientUserId: recipientAccount.userId,
      type: 'DEBIT',
      amountCents: debitOrder.amountCents,
      description: `Debit Order: ${debitOrder.companyName}`,
      dateUtcMillis: admin.firestore.FieldValue.serverTimestamp(),
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      debitOrderId: debitOrderId
    };
    
    await admin.firestore()
      .collection('transactions')
      .add(debitTransaction);
    
    // Create CREDIT transaction for recipient
    const creditTransaction = {
      accountId: recipientAccountId,
      accountOwnerId: recipientAccountId,  // Fixed: should be accountId, not userId
      senderUserId: debitOrder.userId,
      recipientUserId: recipientAccount.userId,
      type: 'CREDIT',
      amountCents: debitOrder.amountCents,
      description: `Debit Order from: ${senderAccount.userName || 'Unknown'}`,
      dateUtcMillis: admin.firestore.FieldValue.serverTimestamp(),
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      debitOrderId: debitOrderId
    };
    
    await admin.firestore()
      .collection('transactions')
      .add(creditTransaction);
    
    // Calculate next payment date based on frequency
    const nextPaymentDate = calculateNextPaymentDate(debitOrder.frequency);
    
    // Update debit order with next payment date
    await admin.firestore()
      .collection('debitOrders')
      .doc(debitOrderId)
      .update({
        nextPaymentDate: nextPaymentDate,
        lastPaymentDate: admin.firestore.FieldValue.serverTimestamp()
      });
    
    console.log(`Debit order ${debitOrderId} executed successfully. Sent R${debitOrder.amountCents/100} from ${senderAccount.userName} to ${recipientAccount.userName}. Next payment: ${nextPaymentDate}`);
    
  } catch (error) {
    console.error(`Error executing debit order ${debitOrderId}:`, error);
  }
}

/**
 * Calculate next payment date based on frequency
 */
function calculateNextPaymentDate(frequency) {
  const now = new Date();
  
  switch (frequency) {
    case 'TEST_10_SEC':
      return new Date(now.getTime() + 10 * 1000);
    case 'TEST_20_SEC':
      return new Date(now.getTime() + 20 * 1000);
    case 'TEST_30_SEC':
      return new Date(now.getTime() + 30 * 1000);
    case 'DAILY':
      return new Date(now.getTime() + 24 * 60 * 60 * 1000);
    case 'WEEKLY':
      return new Date(now.getTime() + 7 * 24 * 60 * 60 * 1000);
    case 'MONTHLY':
    default:
      // Add one month
      const nextMonth = new Date(now);
      nextMonth.setMonth(nextMonth.getMonth() + 1);
      return nextMonth;
  }
}

/**
 * Cloud Function: Send support ticket email when new ticket is created
 * Triggers when a new document is added to the 'supportTickets' collection
 */
exports.sendSupportTicketEmail = onDocumentCreated({
  document: 'supportTickets/{ticketId}',
  region: 'us-central1'
}, async (event) => {
  try {
    const ticketData = event.data.data();
    const ticketId = event.params.ticketId;
    
    console.log(`Processing support ticket: ${ticketId}`);
    console.log('Ticket data:', ticketData);
    
    // Create email content
    const emailSubject = `AccessiBank Support - ${ticketData.issueType} - ${ticketData.subject}`;
    const emailBody = `
New Support Ticket Received

Ticket ID: ${ticketId}
Issue Type: ${ticketData.issueType}
Subject: ${ticketData.subject}
User Email: ${ticketData.userEmail}
User ID: ${ticketData.userId}

Description:
${ticketData.description}

Technical Details:
- App Version: ${ticketData.appVersion}
- Device: ${ticketData.deviceInfo}
- Submitted: ${ticketData.createdAt.toDate().toISOString()}

Please respond to this ticket within 24 hours.

---
AccessiBank Support System
    `.trim();
    
    // For now, we'll use a simple approach - log the email that should be sent
    // In production, you would integrate with an email service like SendGrid, AWS SES, or Gmail SMTP
    console.log('=== SUPPORT TICKET EMAIL ===');
    console.log('To: serotemohale@gmail.com');
    console.log('Subject:', emailSubject);
    console.log('Body:', emailBody);
    console.log('============================');
    
    // TODO: Integrate with email service to actually send the email
    // Example with SendGrid:
    // const sgMail = require('@sendgrid/mail');
    // sgMail.setApiKey(process.env.SENDGRID_API_KEY);
    // await sgMail.send({
    //   to: 'serotemohale@gmail.com',
    //   from: 'support@accessibank.co.za',
    //   subject: emailSubject,
    //   text: emailBody
    // });
    
    return null;
  } catch (error) {
    console.error('Error processing support ticket:', error);
    return null;
  }
});

/**
 * Cloud Function: Send custom welcome email when new user is created
 * Triggers when a new user document is created in Firestore
 */
exports.sendWelcomeEmail = onDocumentCreated({
  document: 'users/{userId}',
  region: 'us-central1'
}, async (event) => {
  try {
    const userData = event.data.data();
    const userEmail = userData.email;
    const userName = userData.name;
    
    console.log(`Sending welcome email to new user: ${userName} (${userEmail})`);
    
    // Get Firebase Auth user to generate verification link
    const userRecord = await admin.auth().getUserByEmail(userEmail);
    
    // Generate email verification link
    const verificationLink = await admin.auth().generateEmailVerificationLink(userEmail);
    
    // Send custom welcome email with verification link
    // Note: This requires configuring email delivery service (SendGrid, AWS SES, etc.)
    // For now, this logs the customized email that would be sent
    
    const customEmailHtml = `
      <p>Welcome to AccessiBank, ${userName}! 🎉</p>
      
      <p>Thank you for creating an account with South Africa's most accessible banking platform. We're excited to have you join us!</p>
      
      <p>Follow this link to verify your email address:</p>
      <p><a href='${verificationLink}'>${verificationLink}</a></p>
      
      <p><strong>⏱️ Please verify within 24 hours</strong> to activate your account and access all features.</p>
      
      <p><strong>✨ What You Can Do with AccessiBank:</strong></p>
      <ul>
        <li>💸 Send and receive money instantly</li>
        <li>💳 Create and manage virtual cards</li>
        <li>📋 Set up debit orders for recurring payments</li>
        <li>👥 Save beneficiaries for quick transfers</li>
        <li>♿ Fully accessible with voice and haptic feedback</li>
        <li>🔒 Secure with PIN and biometric authentication</li>
      </ul>
      
      <p>Once your email is verified, you'll have full access to your account, including real-time transaction notifications and secure money transfers.</p>
      
      <p>If you didn't create an AccessiBank account, you can ignore this email.</p>
      
      <p>Welcome aboard!<br>
      Your AccessiBank Team</p>
      
      <hr>
      
      <p style="color: #6B7280; font-size: 13px;">
        <strong>AccessiBank</strong> - Banking Made Accessible<br>
        South Africa | Secure • Simple • Accessible<br>
        © 2025 AccessiBank. All rights reserved.
      </p>
      
      <p style="color: #9CA3AF; font-size: 12px;">
        Need help? Visit our help center or contact support@accessibank.co.za<br>
        This is an automated message. Please do not reply to this email.
      </p>
    `;
    
    console.log('Custom welcome email HTML generated:');
    console.log(customEmailHtml);
    
    // TODO: Configure email delivery service (SendGrid, AWS SES, Gmail SMTP)
    // For now, Firebase will send the default verification email
    // The custom HTML above can be used when email service is configured
    
    return null;
  } catch (error) {
    console.error('Error in sendWelcomeEmail:', error);
    return null;
  }
});

/**
 * HTTP Function: Check account number
 * Verifies if an account number exists and returns user info
 */
exports.checkAccountNumber = onRequest({
  region: 'us-central1',
  cors: true
}, async (req, res) => {
  try {
    const accountNumber = req.query.accountNumber || req.body.accountNumber;
    
    if (!accountNumber) {
      res.status(400).json({ error: 'Account number is required' });
      return;
    }
    
    console.log(`Checking account number: ${accountNumber}`);
    
    // Query accounts by account number
    const accountsSnapshot = await admin.firestore()
      .collection('accounts')
      .where('accountNumber', '==', accountNumber)
      .get();
    
    if (accountsSnapshot.empty) {
      res.json({ 
        found: false,
        message: `No account found with number ${accountNumber}`
      });
      return;
    }
    
    const accountDoc = accountsSnapshot.docs[0];
    const account = accountDoc.data();
    
    // Get user info
    const userDoc = await admin.firestore()
      .collection('users')
      .doc(account.userId)
      .get();
    
    const user = userDoc.data();
    
    res.json({
      found: true,
      accountNumber: account.accountNumber,
      accountId: accountDoc.id,
      userId: account.userId,
      userName: user?.name || 'Unknown',
      userEmail: user?.email || 'Unknown',
      balance: `R ${(account.balanceCents / 100).toFixed(2)}`,
      accountType: account.accountType
    });
    
  } catch (error) {
    console.error('Error checking account:', error);
    res.status(500).json({ error: error.message });
  }
});

/**
 * Cloud Function: Handle debit order status changes
 * Triggers when a debit order document is updated
 * Processes reversals when status changes to REVERSED
 */
exports.handleDebitOrderStatusChange = onDocumentUpdated({
  document: 'debitOrders/{debitOrderId}',
  region: 'us-central1'
}, async (event) => {
  try {
    const beforeData = event.data.before.data();
    const afterData = event.data.after.data();
    const debitOrderId = event.params.debitOrderId;
    
    // Check if status changed to REVERSED
    if (beforeData.status !== 'REVERSED' && afterData.status === 'REVERSED') {
      console.log(`Processing reversal for debit order ${debitOrderId}`);
      await reverseDebitOrder(debitOrderId, afterData);
    }
  } catch (error) {
    console.error('Error handling debit order status change:', error);
  }
});

/**
 * Helper function to reverse a debit order
 * Refunds the last payment by crediting sender and debiting recipient
 */
async function reverseDebitOrder(debitOrderId, debitOrder) {
  try {
    console.log(`Reversing debit order ${debitOrderId} for ${debitOrder.companyName}`);
    
    // DUPLICATE PREVENTION: Check if reversal was already processed
    if (debitOrder.reversalProcessed) {
      console.log(`Reversal already processed for debit order ${debitOrderId}, skipping`);
      return;
    }
    
    // Mark as processing to prevent duplicate reversals (optimistic lock)
    await admin.firestore()
      .collection('debitOrders')
      .doc(debitOrderId)
      .update({
        reversalProcessed: true
      });
    
    // Get the SENDER's account (person who created the debit order)
    const senderAccountsSnapshot = await admin.firestore()
      .collection('accounts')
      .where('userId', '==', debitOrder.userId)
      .limit(1)
      .get();
    
    if (senderAccountsSnapshot.empty) {
      console.log(`No sender account found for reversal ${debitOrderId}`);
      return;
    }
    
    const senderAccountDoc = senderAccountsSnapshot.docs[0];
    const senderAccount = senderAccountDoc.data();
    const senderAccountId = senderAccountDoc.id;
    
    // Get the RECIPIENT's account
    const recipientAccountsSnapshot = await admin.firestore()
      .collection('accounts')
      .where('accountNumber', '==', debitOrder.accountId)
      .limit(1)
      .get();
    
    if (recipientAccountsSnapshot.empty) {
      console.log(`No recipient account found for reversal ${debitOrderId}`);
      return;
    }
    
    const recipientAccountDoc = recipientAccountsSnapshot.docs[0];
    const recipientAccount = recipientAccountDoc.data();
    const recipientAccountId = recipientAccountDoc.id;
    
    // Check if recipient has sufficient balance for reversal (initial check)
    if (recipientAccount.balanceCents < debitOrder.amountCents) {
      console.log(`Recipient has insufficient balance for reversal ${debitOrderId}`);
      await admin.firestore()
        .collection('debitOrders')
        .doc(debitOrderId)
        .update({
          status: 'REVERSAL_FAILED',
          lastFailureReason: 'Recipient has insufficient balance for reversal',
          lastFailureDate: admin.firestore.FieldValue.serverTimestamp()
        });
      return;
    }
    
    // ATOMIC TRANSACTION: Update both balances atomically to prevent race conditions
    const db = admin.firestore();
    await db.runTransaction(async (transaction) => {
      const senderRef = db.collection('accounts').doc(senderAccountId);
      const recipientRef = db.collection('accounts').doc(recipientAccountId);
      
      const senderDoc = await transaction.get(senderRef);
      const recipientDoc = await transaction.get(recipientRef);
      
      const currentSenderBalance = senderDoc.data().balanceCents;
      const currentRecipientBalance = recipientDoc.data().balanceCents;
      
      // Verify recipient still has sufficient balance (double-check for race condition)
      if (currentRecipientBalance < debitOrder.amountCents) {
        throw new Error('Recipient has insufficient balance for reversal during transaction');
      }
      
      // Update both balances atomically (reverse the payment)
      transaction.update(senderRef, {balanceCents: currentSenderBalance + debitOrder.amountCents});
      transaction.update(recipientRef, {balanceCents: currentRecipientBalance - debitOrder.amountCents});
    });
    
    // Create CREDIT transaction for sender (refund) - DON'T notify, they initiated it
    const creditTransaction = {
      accountId: senderAccountId,
      accountOwnerId: senderAccountId,
      senderUserId: recipientAccount.userId,  // Kaelo18 (giving money back)
      recipientUserId: debitOrder.userId,     // Mohale16 (receiving refund)
      type: 'CREDIT',
      amountCents: debitOrder.amountCents,
      description: `Debit Order Reversal: ${debitOrder.companyName}`,
      dateUtcMillis: admin.firestore.FieldValue.serverTimestamp(),
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      debitOrderId: debitOrderId,
      skipNotification: true  // Don't notify Mohale16, they initiated the reversal
    };
    
    await admin.firestore()
      .collection('transactions')
      .add(creditTransaction);
    
    // Create DEBIT transaction for recipient (money taken back) - NOTIFY this person
    const debitTransaction = {
      accountId: recipientAccountId,
      accountOwnerId: recipientAccountId,
      senderUserId: senderAccount.userId,     // Mohale16 (initiated reversal)
      recipientUserId: recipientAccount.userId, // Kaelo18 (should be notified)
      type: 'DEBIT',
      amountCents: debitOrder.amountCents,
      description: `Debit Order Reversal from: ${senderAccount.userName || 'Unknown'}`,
      dateUtcMillis: admin.firestore.FieldValue.serverTimestamp(),
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      debitOrderId: debitOrderId
    };
    
    await admin.firestore()
      .collection('transactions')
      .add(debitTransaction);
    
    console.log(`Debit order ${debitOrderId} reversed successfully. Refunded R${debitOrder.amountCents/100} to ${senderAccount.userName}`);
    
  } catch (error) {
    console.error(`Error reversing debit order ${debitOrderId}:`, error);
  }
}
