/*
 * Copyright (c) 2026.
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with this program.  If not, see http://www.gnu.org/licenses/.
 */
package labs.pm.data;

import labs.pm.data.exceptions.ProductManagerException;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.MessageFormat;
import java.text.NumberFormat;
import java.text.ParseException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.*;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * @author manana
 **/

@SuppressWarnings({"unchecked", "unused", "FieldMayBeFinal"})
// No ponemos value = "unchecked" porque es redundante en este caso, si fuese otro nombre de valor, sí sería necesario.

public class ProductManager {
    private Product product;
    private Review review;

    private static final Logger logger = Logger.getLogger(ProductManager.class.getName());

    private final ResourceBundle config = ResourceBundle.getBundle("labs.pm.data.config");
    private final MessageFormat reviewFormat = new MessageFormat(config.getString("review.data.format"));
    private final MessageFormat productFormat = new MessageFormat(config.getString("product.data.format"));

    private Review[] reviews = new Review[5];
    private Map<Product, List<Review>> products = new HashMap<>();
    private static final Map<String, ResourceFormatter> formatters =
            Map.of("en-GB", new ResourceFormatter(Locale.UK),
                    "en-US", new ResourceFormatter(Locale.US),
                    "es-ES", new ResourceFormatter(Locale.of("es", "ES")),
                    "fr-FR", new ResourceFormatter(Locale.FRANCE),
                    "zh-CN", new ResourceFormatter(Locale.CHINA));

//    private ResourceFormatter formatter;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Lock writeLock = lock.writeLock();
    private final Lock readLock = lock.readLock();

    //region ==== Cargamos las rutas donde vamos a guardar los archivos ====

    private final Path reportsFolder = Path.of(config.getString("reports.folder"));
    private final Path dataFolder = Path.of(config.getString("data.folder"));
    private final Path tempFolder = Path.of(config.getString("temp.folder"));

    //endregion

    private static final ProductManager pm = new ProductManager();

    public ProductManager() {
//        changeLocale(languageTag);
        loadAllData();
    }

//    public ProductManager (Locale locale){
//        this(locale.toLanguageTag());
//    }

    public ResourceFormatter changeLocale(String languageTag) {
        return formatters.getOrDefault(languageTag, formatters.get("es-ES"));
    }

    public static Set<String> getSupportedLocales() {
        return formatters.keySet();
    }

    public static ProductManager getInstance() {
        return pm;
    }

    public Product createProduct(int id, String name, BigDecimal price, Rating rating, LocalDate bestBefore) {

        Product product = null;

        try {
            writeLock.lock();

            product = new Food(id, name, price, rating, bestBefore);

            //Crear listado de reseñas por producto
            products.putIfAbsent(product, new ArrayList<>());
        } catch (Exception e) {
            logger.log(Level.INFO, "Error adding product " + e.getMessage());
            return null;
        } finally {
            writeLock.unlock();
        }
        return product;
    }

    public Product createProduct(int id, String name, BigDecimal price, Rating rating) {

        Product product = null;
        try {
            writeLock.lock();

            product = new Drink(id, name, price, rating);

            //Crear listado de reseñas por producto
            products.putIfAbsent(product, new ArrayList<>());
        } catch (Exception e) {
            logger.log(Level.INFO, "Error adding product " + e.getMessage());
            return null;
        } finally {
            writeLock.unlock();
        }
        return product;
    }

    private Product reviewProduct(Product product, Rating rating, String comments) {

        List<Review> reviews = products.get(product);
        products.remove(product, reviews);

        reviews.add(new Review(rating, comments));

//        int sum= 0;
//        for (Review review: reviews){
//            sum += review.rating().ordinal();
//        }
//
//        this.product = product.applyRating(Rateable.convert(Math.round(sum/reviews.size())));

        product = product.applyRating(
                Rateable.convert(
                        (int) Math.round(reviews.stream()
                                .mapToInt(r -> r.rating().ordinal())
                                .average()
                                .orElse(0)
                        )
                )
        );

        products.putIfAbsent(product, reviews);

        return product;
    }

    public Product reviewProduct(int id, Rating rating, String comments) {
        try {
            writeLock.lock();
            return reviewProduct(findProduct(id), rating, comments);
        } catch (ProductManagerException e) {
            logger.log(Level.INFO, e.getMessage());
            return null;
        } finally {
            writeLock.unlock();
        }
    }

    private void printProductReport(Product product, String languageTag, String client) throws IOException {

        ResourceFormatter formatter = changeLocale(languageTag);

        List<Review> reviews = products.get(product);

//        StringBuilder txt = new StringBuilder();

        Path productFile = reportsFolder.resolve(
                MessageFormat.format(config.getString("report.file"), product.getId(), client)
        );

        try (PrintWriter out = new PrintWriter(new OutputStreamWriter
                (Files.newOutputStream(productFile, StandardOpenOption.CREATE), "UTF-8"))) {
            out.append(formatter.formatProduct(product) + System.lineSeparator()); // Le añadimos un '\n' universal con el System.lineSeparator.

            /*//        for (Review review : reviews) {
//            if (review == null){
//                break;
//            }
//
//            txt.append(formatter.formatReview(review));
//            txt.append('\n');
//
//            if (reviews.isEmpty()){
//                txt.append(formatter.getText("no.reviews"));
//                txt.append('\n');
//            }
//
//        }

            // Otra forma de hacer lo del else sería:*/
            reviews.stream().forEach(r -> out.append(formatter.formatReview(r) + System.lineSeparator()));

//        txt.append('\n');

            if (reviews.isEmpty()) {
                out.append(formatter.getText("no.reviews") + System.lineSeparator());
            } else out.append(reviews.stream()
                    .map(r -> formatter.formatReview(r) + System.lineSeparator())
                    .collect(Collectors.joining())
            );
//            System.out.println(out);
        }
//        Collections.sort(reviews);
    }

    public void printProductReport(int id, String languageTag, String client) {
        try {
            writeLock.lock();
            printProductReport(findProduct(id), languageTag, client);
        } catch (ProductManagerException e) {
            logger.log(Level.INFO, e.getMessage());
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Error printing product report " + e.getMessage());
        }finally {
            writeLock.unlock();
        }
    }

    public void printProducts(Predicate<Product> filter, Comparator<Product> sorter, String languageTag) {
//        List<Product> productList = new ArrayList<>(products.keySet());
//        productList.sort(sorter);

        try {
            readLock.lock();

            StringBuilder txt = new StringBuilder();

            products.keySet()
                    .stream()
                    .sorted(sorter)
                    .filter(filter)
                    .forEach(p -> txt.append(changeLocale(languageTag).formatProduct(p) + '\n')); // Otra forma de hacerlo, sin crear variable formatter.

            System.out.println(txt);

        }finally {
            readLock.unlock();
        }

//        for(Product product: productList){
//            txt.append(formatter.formatProduct(product));
//            txt.append('\n');
//        }

    }

    private List<Review> loadReviews(Product product) {
        List<Review> reviews = null;

        Path file = dataFolder.resolve(MessageFormat.format(config.getString("reviews.data.file"),
                product.getId())
        );

        if (Files.notExists(file)) {
            reviews = new ArrayList<>();
        } else {
            try {
                reviews = Files.lines(file, Charset.forName("UTF-8"))
                        .map(text -> parseReview(text))
                        .filter(review -> review != null)
                        .collect(Collectors.toList());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        return reviews;
    }

    private Product loadProduct(Path file) {

        Product product = null;

        try {
            product = parseProduct(Files.lines(dataFolder.resolve(file),
                            Charset.forName("UTF-8"))
                    //.peek(System.out::println)
                    .findFirst().orElseThrow());
        } catch (IOException e) {
            logger.log(Level.WARNING, "Error loading product" + e.getMessage());
        }

        return product;
    }

    private void loadAllData() {
        try {
            products = Files.list(dataFolder)
                    .filter(file -> file.getFileName().toString().startsWith("product"))
//                    .peek(System.out::println)
                    .map(file -> loadProduct(file))
                    .filter(product -> product != null)
                    .collect(Collectors.toMap(product -> product, product -> loadReviews(product)));
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Error loading data " + e.getMessage(), e);
        }
    }

    public void restoreData() {
        try {
            Path tempFile = Files.list(tempFolder).filter(path -> path.getFileName().toString().endsWith("tmp"))
                    .findFirst().orElseThrow();

            try (ObjectInputStream in = new ObjectInputStream(
                    Files.newInputStream(tempFile, StandardOpenOption.DELETE_ON_CLOSE))
            ) {
                products = (HashMap) in.readObject();
            }

        } catch (Exception e) {
            logger.log(Level.SEVERE, "Error restoring data " + e.getMessage(), e);
        }
    }

    public void dumpData() {
        try {
            if (Files.notExists(tempFolder)) {
                Files.createDirectory(tempFolder);
            }
            Path tempFile = tempFolder.resolve(MessageFormat.format(config.getString("temp.file"), Instant.now()
                    .toString().replace(":", "")));
            try (ObjectOutputStream out = new ObjectOutputStream(
                    Files.newOutputStream(tempFile, StandardOpenOption.CREATE))
            ) {
                out.writeObject(products);
                products = new HashMap<>();
            }
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Error dumping data " + e.getMessage(), e);
        }
    }

    private Review parseReview(String text) throws ProductManagerException {
        Review review = null;
        try {
            Object[] values = reviewFormat.parse(text);
            review = new Review(
                    Rateable.convert(Integer.parseInt((String) values[0])),
                    (String) values[1]);
        } catch (ParseException | NumberFormatException e) {
            logger.log(Level.WARNING, "Error parsing review " + text, e.getMessage());
            throw new ProductManagerException("Unable to parse review");
        }
        return review;
    }

    private Product parseProduct(String text) {

        Product product = null;

        try {
            Object[] values = productFormat.parse(text);

            int id = Integer.parseInt((String) values[1]);

            String name = (String) values[2];

            BigDecimal price = BigDecimal.valueOf(Double.parseDouble((String) values[3]));

            Rating rating = Rateable.convert(Integer.parseInt((String) values[4]));

            switch ((String) values[0]) {
                case "D":
                    product = new Drink(id, name, price, rating);
                    break;
                case "F":
//                    LocalDate bestBefore = LocalDate.parse((String) values[5], formatter.dateFomat);
                    LocalDate bestBefore = LocalDate.parse((String)values[5]);
                    product = new Food(id, name, price, rating, bestBefore);
                    break;
            }

        } catch (ParseException | NumberFormatException | DateTimeParseException e) {
//            throw new RuntimeException(e);
            logger.log(Level.WARNING, "Error parsing product " + text, e.getMessage());
            e.printStackTrace();
        }

        return product;

    }

    public Map<String, String> getDiscounts(String languageTag) {


        try {
            readLock.lock();

            ResourceFormatter formatter = changeLocale(languageTag);

            return products.keySet()
                    .stream()
                    .collect(Collectors.groupingBy((Product product) -> product.getRating().getStars(),
                            Collectors.collectingAndThen(
                                    Collectors.summingDouble(
                                            (Product product) -> product.getDiscount().doubleValue()
                                    ),
                                    (Double discount) -> formatter.moneyFormat.format(discount)
                            )
                    ));
        }finally {
            readLock.unlock();
        }
    }

    public Product findProduct(int id) throws ProductManagerException {
//        Product result = null;
//
//        for (Product product : products.keySet()) {
//            if (product.getId() == id) {
//                result = product;
//                break;
//            }
//        }
//        return result;
        try {
            readLock.lock();

            return products.keySet()
                    .stream()
                    .filter(p -> p.getId() == id)
                    .findFirst()
//                       .orElseGet(() -> null)
//                       .get()
                    .orElseThrow(() -> new ProductManagerException("Product with id: " + id + " not found."))
                    ;
        } finally {
            readLock.unlock();
        }
    }

    // Clase estática anidada

    private static class ResourceFormatter {
        private Locale locale;
        private ResourceBundle resources;
        private DateTimeFormatter dateFomat;
        private NumberFormat moneyFormat;

        // Lógica previamente en el constructor de ProductManager
        private ResourceFormatter(Locale locale) {
            this.locale = locale;
            resources = ResourceBundle.getBundle("labs.pm.data.resources", locale);
            dateFomat = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).localizedBy(locale);
            moneyFormat = NumberFormat.getCurrencyInstance(locale);
        }

        private String formatProduct(Product product) {
            String type = switch (product) {
                case Food food -> resources.getString("food");
                case Drink drink -> resources.getString("drink");
            };

            return MessageFormat.format(resources.getString("product"),
                    product.getName(),
                    moneyFormat.format(product.getPrice()),
                    product.getRating().getStars(),
                    dateFomat.format(product.getBestBefore()),
                    type);
        }

        private String formatReview(Review review) {
            return MessageFormat.format(resources.getString("review"),
                    review.rating().getStars(),
                    review.comments());
        }

        private String getText(String key) {
            return resources.getString(key);
        }

    }

}
//        review = new Review(rating, comments);


//        if(reviews[reviews.length - 1] != null){
//            reviews = Arrays.copyOf(reviews, reviews.length + 5);
//        }

//        int sum = 0, i = 0;
//        // Creamos una 'flag'
//        boolean reviewed = false;
//
//        while (i < reviews.length && !reviewed){
//            if(reviews[i] == null){
//                reviews[i] = new Review(rating, comments);
//                reviewed = true;
//            }
//            sum += reviews[i].rating().ordinal();
//            ++i;
//        }

//        this.product = product.applyRating(rating);
//        this.product = product.applyRating(Rateable.convert(Math.round((float)sum / i)));


//    public void printProductReport(){
//        StringBuilder txt = new StringBuilder();
//        txt.append(product); // Append llama al toString de Product
//        txt.append('\n');
//
//        if(review != null){
//            txt.append(review);
//        }else txt.append("Not reviewed.");
//
//        txt.append('\n');
//
//        System.out.println(txt);
//    }
