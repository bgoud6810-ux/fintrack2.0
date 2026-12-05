package fintrack.model;

/**
 * Represents a saved contact for quick payments and chat.
 */
public class Contact {
    private final String contactId;
    private final String ownerUserId;
    private final String contactUserId;
    private final String name;
    private final String mobileNumber;
    private final String paymentId;
    private final String avatarColor;

    public Contact(String contactId, String ownerUserId, String contactUserId, String name,
                   String mobileNumber, String paymentId, String avatarColor) {
        this.contactId = contactId;
        this.ownerUserId = ownerUserId;
        this.contactUserId = contactUserId;
        this.name = name;
        this.mobileNumber = mobileNumber;
        this.paymentId = paymentId;
        this.avatarColor = avatarColor != null ? avatarColor : "#6C5CE7";
    }

    public String getContactId() {
        return contactId;
    }

    public String getOwnerUserId() {
        return ownerUserId;
    }

    public String getContactUserId() {
        return contactUserId;
    }

    public String getName() {
        return name;
    }

    public String getMobileNumber() {
        return mobileNumber;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public String getAvatarColor() {
        return avatarColor;
    }
}

