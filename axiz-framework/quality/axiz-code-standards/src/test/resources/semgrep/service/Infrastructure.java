package example.infrastructure;

class Infrastructure {
  final Object lock = new Object();
  void maintenance() {
    // ok: axiz-no-synchronized-business-block
    synchronized (lock) { perform(); }
  }
  void perform() {}
}
