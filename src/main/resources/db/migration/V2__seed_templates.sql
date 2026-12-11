-- Five starter templates (Day 1 to Day 5). Edit them from the dashboard.

INSERT INTO email_template (day_number, subject, body, active) VALUES
(1, 'Welcome aboard, {{name}}!',
'Hi {{name}},

Welcome to the product! This is Day {{day}} of your onboarding.

Today, just log in and look around. Over the next few days we will send one short email a day to help you get set up.

Cheers,
The OnboardIQ team', TRUE),

(2, 'Day {{day}}: set up your workspace',
'Hi {{name}},

Day {{day}} is all about setup. Take five minutes to:
- complete your profile
- invite one teammate
- connect the tool you use most

Reply to this email if anything gets in your way.

The OnboardIQ team', TRUE),

(3, '3 tips to get more done, {{name}}',
'Hi {{name}},

Here are three tips our most productive users swear by:
1. Use keyboard shortcuts (press ? anywhere to see them).
2. Save views for the work you check every day.
3. Turn on the daily summary so nothing slips.

The OnboardIQ team', TRUE),

(4, 'Day {{day}}: automate the boring parts',
'Hi {{name}},

On Day {{day}}, try setting up one automation: a recurring task, a reminder or an integration that moves data for you.

Small automations add up fast.

The OnboardIQ team', TRUE),

(5, 'You made it, {{name}}!',
'Hi {{name}},

This is the last email of your onboarding (Day {{day}}). You now know the essentials.

Thanks for sticking with us. If you ever need help, just reply.

The OnboardIQ team', TRUE);
