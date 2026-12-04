/*
 * Copyright (c) 2026.
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with this program.  If not, see http://www.gnu.org/licenses/.
 */

package labs.pm.app;

import labs.pm.data.*;
import labs.pm.data.exceptions.ProductManagerException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * {@code Shop} class represents an application that manages products
 * @version 4.0
 * @author Oracle
 */

public class Shop {

    public static void main(String[] args) {

        try{
            ProductManager pm = ProductManager.getInstance();
            AtomicInteger clientAccount = new AtomicInteger(0);

            Callable<String> client = () -> {
                String clientID = "Client " + clientAccount.incrementAndGet();
                String threadName = Thread.currentThread().getName();
                int productId = ThreadLocalRandom.current().nextInt(9) + 101;

                String languageTag = ProductManager.getSupportedLocales().stream()
                        .skip(ThreadLocalRandom.current().nextInt(4))
                        .findFirst().get();

                StringBuilder log = new StringBuilder();
                log.append(clientID + " " + threadName + "\n-\tStart of log\t-\n");
                log.append(pm.getDiscounts(languageTag).entrySet().stream()
                        .map(entry -> entry.getKey() + "\t" + entry.getValue())
                        .collect(Collectors.joining("\n")));

                Product product = pm.reviewProduct(productId, Rateable.convert(ThreadLocalRandom.current().nextInt(6)), "Yet another review.");

                log.append((product != null) ? "\nProduct " + productId + " reviewed\n"
                        : "\nProduct " + productId + " not reviewed\n");

                pm.printProductReport(productId, languageTag, clientID);

                log.append(clientID + " generated report for " + productId + " product.");

                log.append("\n-\tEnd of log\t-\n");

                return log.toString();
            };

            List<Callable<String>> clients = Stream.generate(() -> client) // Flujo infinito de callables,
                    .limit(15) // como no queremos esto, lo limitamos a 5.
                    .toList();

            ExecutorService executorService = Executors.newFixedThreadPool(10);

            List<Future<String>> results = executorService.invokeAll(clients);

            executorService.shutdown();

            results.stream().forEach(result -> {
                        try {
                            System.out.println(result.get());
                        } catch (ExecutionException | InterruptedException e) {
                            Logger.getLogger(Shop.class.getName()).log(Level.SEVERE
                                    , "Error retrieving client log.", e);
                        }
                    }
            );

        } catch (ProductManagerException e) {
            Logger.getLogger(Shop.class.getName()).log(Level.WARNING, "Error en el formato del producto.", e);
        } catch (InterruptedException e){
            Logger.getLogger(Shop.class.getName()).log(Level.SEVERE, "Error invoking clients.", e);
        }

    }
}
