package forge.card;

import forge.card.mana.ManaCost;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The types and the mana cost of every common card face in a card name index, so that a lazily loaded
 * database can filter faces without reading their scripts. Rows follow the order of the index's names.
 */
public final class CardFaceIndex {
    public static final CardFaceIndex EMPTY = new Builder().build(new ArrayList<>());

    private final List<String> types;
    private final List<String> costs;
    /** 1-based positions in {@link #types}; 0 is a name that belongs to no common card face. */
    private final char[] typeRows;
    private final char[] costRows;

    private CardFaceIndex(List<String> types, List<String> costs, char[] typeRows, char[] costRows) {
        this.types = types;
        this.costs = costs;
        this.typeRows = typeRows;
        this.costRows = costRows;
    }

    /**
     * The names whose face passes the filter, in index order. The filter sees a face with only its types and
     * mana cost, named by its index name. A filter that reads anything else must accept such a face and be checked again
     * on the loaded card: that check can drop a name, but not bring back one the filter rejected here.
     */
    public List<String> matching(Collection<String> names, Predicate<ICardFace> filter) {
        final List<CardType> parsedTypes = new ArrayList<>(types.size());
        for (String type : types) {
            parsedTypes.add(CardType.parse(type, false));
        }
        final List<ManaCost> parsedCosts = new ArrayList<>(costs.size());
        for (String cost : costs) {
            parsedCosts.add(ManaCost.deserialize(cost));
        }
        final List<String> result = new ArrayList<>();
        int row = 0;
        for (String name : names) {
            final int type = typeRows[row];
            final int cost = costRows[row];
            row++;
            if (type == 0) {
                continue;
            }
            final CardFace face = new CardFace(name);
            face.setType(parsedTypes.get(type - 1));
            face.setManaCost(parsedCosts.get(cost));
            if (filter.test(face)) {
                result.add(name);
            }
        }
        return result;
    }

    public void write(DataOutput out) throws IOException {
        writeTable(out, types);
        writeTable(out, costs);
        for (int row = 0; row < typeRows.length; row++) {
            out.writeChar(typeRows[row]);
            out.writeChar(costRows[row]);
        }
    }

    public static CardFaceIndex read(DataInput in, int names) throws IOException {
        final List<String> types = readTable(in);
        final List<String> costs = readTable(in);
        final char[] typeRows = new char[names];
        final char[] costRows = new char[names];
        for (int row = 0; row < names; row++) {
            typeRows[row] = in.readChar();
            costRows[row] = in.readChar();
            if (typeRows[row] > types.size() || (typeRows[row] != 0 && costRows[row] >= costs.size())) {
                throw new IOException("card face row is out of range");
            }
        }
        return new CardFaceIndex(types, costs, typeRows, costRows);
    }

    private static void writeTable(DataOutput out, List<String> table) throws IOException {
        out.writeChar(table.size());
        for (String value : table) {
            out.writeUTF(value);
        }
    }

    private static List<String> readTable(DataInput in) throws IOException {
        final int size = in.readChar();
        final List<String> table = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            table.add(in.readUTF());
        }
        return table;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof CardFaceIndex)) {
            return false;
        }
        final CardFaceIndex that = (CardFaceIndex) other;
        return types.equals(that.types) && costs.equals(that.costs)
                && Arrays.equals(typeRows, that.typeRows) && Arrays.equals(costRows, that.costRows);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(typeRows) + Arrays.hashCode(costRows);
    }

    /** Collects faces while the name index is built, keeping no script data. */
    public static final class Builder {
        private final Map<String, Integer> types = new LinkedHashMap<>();
        private final Map<String, Integer> costs = new LinkedHashMap<>();
        private final Map<String, int[]> faces = new HashMap<>();

        public void add(String name, ICardFace face) {
            final String type = face.getType().toString().replace(" - ", " ");
            final String cost = ManaCost.serialize(face.getManaCost());
            faces.putIfAbsent(name, new int[] {
                    types.computeIfAbsent(type, t -> types.size() + 1), costs.computeIfAbsent(cost, c -> costs.size()) });
        }

        /** @param names every name of the finished index, in its order */
        public CardFaceIndex build(Collection<String> names) {
            if (types.size() > Character.MAX_VALUE || costs.size() > Character.MAX_VALUE) {
                throw new IllegalStateException("Too many different type lines or mana costs to index");
            }
            final char[] typeRows = new char[names.size()];
            final char[] costRows = new char[names.size()];
            int row = 0;
            for (String name : names) {
                final int[] face = faces.get(name);
                if (face != null) {
                    typeRows[row] = (char) face[0];
                    costRows[row] = (char) face[1];
                }
                row++;
            }
            return new CardFaceIndex(new ArrayList<>(types.keySet()), new ArrayList<>(costs.keySet()), typeRows, costRows);
        }
    }
}
