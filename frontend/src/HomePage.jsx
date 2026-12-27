import './registration.css'
import './home.css'

export default function HomePage() {
  return (
    <div className="registration home">
      <header>
        <strong>IT Подряд</strong>
        <nav aria-label="Аккаунт">
          <a href="/login">Войти</a>
          <a href="/register">Регистрация</a>
        </nav>
      </header>
      <main>
        <section className="intro">
          <div>
            <h1>От задания <span>до безопасной оплаты</span></h1>
            <p className="lead">Находите проверенных исполнителей, договаривайтесь об условиях и работайте через безопасную сделку.</p>
            <a href="#safety">Как работает безопасная сделка <span aria-hidden="true">↓</span></a>
          </div>
          <div>
            <article>
              <h2>Для заказчиков</h2>
              <p>Опишите задачу, получите отклики и выберите подходящего исполнителя.</p>
              <a href="/orders/new">Разместить задание <span aria-hidden="true">→</span></a>
            </article>
            <article>
              <h2>Для исполнителей</h2>
              <p>Выберите интересный проект, предложите свои условия и приступайте к работе.</p>
              <a href="/orders">Найти проект <span aria-hidden="true">→</span></a>
            </article>
          </div>
        </section>
        <section id="safety">
          <b>Безопасная сделка</b>
          <h2>Защищаем интересы обеих сторон</h2>
          <div className="terms">
            <div>
              <h3>Заказчику</h3>
              <ul>
                <li>Выбирайте исполнителей с подтверждённой квалификацией.</li>
                <li>Согласуйте стоимость, сроки и требования к результату.</li>
                <li>Проверяйте работу до перечисления оплаты.</li>
              </ul>
            </div>
            <div>
              <h3>Исполнителю</h3>
              <ul>
                <li>Приступайте к работе, когда оплата уже зарезервирована.</li>
                <li>Работайте на заранее согласованных условиях.</li>
                <li>Получайте оплату после приёмки результата.</li>
              </ul>
            </div>
          </div>
          <aside>
            <h3>Если возникнут разногласия</h3>
            <p>Команда площадки поможет разобраться в ситуации и разрешить спор.</p>
          </aside>
        </section>
      </main>
    </div>
  )
}
