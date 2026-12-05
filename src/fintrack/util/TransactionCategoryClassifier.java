package fintrack.util;

import fintrack.model.TransactionCategory;
import fintrack.model.TransactionType;

import java.util.Locale;

/**
 * Classifies persisted transaction descriptions into FinTrack domain categories
 * without requiring schema modifications to the MySQL {@code transactions} table.
 */
public final class TransactionCategoryClassifier {

    private TransactionCategoryClassifier() {
    }

    /**
     * Infers the semantic {@link TransactionCategory} from a transaction's type and description.
     */
    public static TransactionCategory classify(TransactionType type, String description) {
        if (type == null) {
            return TransactionCategory.OTHER;
        }
        switch (type) {
            case DEPOSIT:
                return TransactionCategory.DEPOSIT;
            case WITHDRAWAL:
                return TransactionCategory.WITHDRAWAL;
            case TRANSFER:
            case RECEIVED:
                return TransactionCategory.TRANSFER;
            case EXPENSE:
            default:
                return classifyExpenseDescription(description);
        }
    }

    private static TransactionCategory classifyExpenseDescription(String description) {
        if (description == null || description.isBlank()) {
            return TransactionCategory.OTHER;
        }
        String d = description.toLowerCase(Locale.ROOT);

        // Optional explicit category hint prefix e.g. "[FOOD]" if present
        if (d.contains("[food]")) return TransactionCategory.FOOD;
        if (d.contains("[transport]")) return TransactionCategory.TRANSPORT;
        if (d.contains("[shopping]")) return TransactionCategory.SHOPPING;
        if (d.contains("[bills]")) return TransactionCategory.BILLS;
        if (d.contains("[education]")) return TransactionCategory.EDUCATION;
        if (d.contains("[entertainment]")) return TransactionCategory.ENTERTAINMENT;
        if (d.contains("[personal]")) return TransactionCategory.PERSONAL;

        if (containsAny(d, "education", "course", "tuition", "bookstore", "book", "books",
                "college", "university", "exam", "udemy", "coursera", "workshop",
                "stationery", "library", "certification")) {
            return TransactionCategory.EDUCATION;
        }
        if (containsAny(d, "food", "restaurant", "dining", "cafe", "coffee", "croissant",
                "lunch", "dinner", "breakfast", "grocery", "groceries", "supermarket",
                "bakery", "zomato", "swiggy", "blinkit", "bigbasket", "biryani", "pizza")) {
            return TransactionCategory.FOOD;
        }
        if (containsAny(d, "transport", "cab", "uber", "ola", "metro", "auto", "bus",
                "train", "flight", "travel", "fuel", "petrol", "diesel", "indianoil",
                "hpcl", "bpcl", "parking", "toll", "commute", "irctc")) {
            return TransactionCategory.TRANSPORT;
        }
        if (containsAny(d, "bill", "electricity", "power", "water", "gas", "internet",
                "wifi", "broadband", "airtel", "jio", "mobile recharge", "recharge",
                "dth", "rent", "apartment", "subscription", "netflix", "spotify", "prime")) {
            return TransactionCategory.BILLS;
        }
        if (containsAny(d, "entertainment", "movie", "cinema", "pvr", "inox", "concert",
                "game", "gaming", "theatre", "event", "match", "ticket")) {
            return TransactionCategory.ENTERTAINMENT;
        }
        if (containsAny(d, "health", "healthcare", "pharmacy", "medical", "medicine",
                "clinic", "doctor", "hospital", "apollo", "gym", "fitness", "salon",
                "wellness", "personal care")) {
            return TransactionCategory.PERSONAL;
        }
        if (containsAny(d, "shopping", "amazon", "flipkart", "myntra", "mall", "store",
                "apparel", "clothes", "clothing", "shoes", "electronics", "earbuds",
                "watch", "lifestyle", "decathlon")) {
            return TransactionCategory.SHOPPING;
        }
        return TransactionCategory.OTHER;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}
