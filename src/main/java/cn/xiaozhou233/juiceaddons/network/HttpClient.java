package cn.xiaozhou233.juiceaddons.network;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.*;
import org.jspecify.annotations.NonNull;

public class HttpClient {

  private static final MediaType JSON =
          MediaType.get("application/json; charset=utf-8");

  private static final ThreadFactory THREAD_FACTORY =
          new ThreadFactory() {
            private final AtomicInteger counter = new AtomicInteger();

            @Override
            public Thread newThread(@NonNull Runnable runnable) {
              Thread thread = new Thread(
                      runnable,
                      "JuiceAddons HTTP " + counter.incrementAndGet()
              );
              thread.setDaemon(true);
              return thread;
            }
          };

  private static final OkHttpClient CLIENT =
          new OkHttpClient.Builder()
                  .dispatcher(new Dispatcher(
                          Executors.newCachedThreadPool(THREAD_FACTORY)
                  ))
                  .connectTimeout(20, TimeUnit.SECONDS)
                  .readTimeout(30, TimeUnit.SECONDS)
                  .writeTimeout(30, TimeUnit.SECONDS)
                  .callTimeout(60, TimeUnit.SECONDS)
                  .retryOnConnectionFailure(true)
                  .build();

  private HttpClient() {}

  public static OkHttpClient getClient() {
    return CLIENT;
  }

  public static void shutdown() {
    CLIENT.dispatcher().cancelAll();
    CLIENT.connectionPool().evictAll();
    CLIENT.dispatcher().executorService().shutdownNow();
  }

  public static Response get(String url) throws IOException {
    Request request = new Request.Builder()
            .url(url)
            .get()
            .build();

    return CLIENT.newCall(request).execute();
  }

  public static Response post(String url, String json) throws IOException {
    RequestBody body = RequestBody.create(json, JSON);

    Request request = new Request.Builder()
            .url(url)
            .post(body)
            .build();

    return CLIENT.newCall(request).execute();
  }

  public static void getAsync(String url, Callback callback) {
    Request request = new Request.Builder()
            .url(url)
            .get()
            .build();

    CLIENT.newCall(request).enqueue(callback);
  }

  public static void postAsync(String url, String json, Callback callback) {
    RequestBody body = RequestBody.create(json, JSON);

    Request request = new Request.Builder()
            .url(url)
            .post(body)
            .build();

    CLIENT.newCall(request).enqueue(callback);
  }
}